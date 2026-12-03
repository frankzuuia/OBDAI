package com.frkqr.obdai.engine

import com.frkqr.obdai.engine.model.CopilotProviderId
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.model.WizardStateSnapshotPayload
import com.frkqr.obdai.engine.model.WizardStepPayload
import com.frkqr.obdai.engine.voice.AdaptiveCabinVadProcessor
import com.frkqr.obdai.engine.voice.CabinVadTransition
import com.frkqr.obdai.engine.voice.CopilotEdgeException
import com.frkqr.obdai.engine.voice.HttpUrlCopilotTransport
import com.frkqr.obdai.engine.voice.ObdAiCopilotClient
import com.frkqr.obdai.engine.voice.VoiceTurnCoordinator
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.sin

class CabinVoiceAndCopilotClientTest {

    private fun generateSinePcm16(
        amplitude: Int,
        frequencyHz: Double,
        sampleRateHz: Int = 16_000,
        samplesCount: Int = 320
    ): ShortArray {
        val out = ShortArray(samplesCount)
        for (i in 0 until samplesCount) {
            val angle = (2.0 * PI * frequencyHz * i.toDouble()) / sampleRateHz.toDouble()
            out[i] = (sin(angle) * amplitude).toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    @Test
    fun `BG4-01 AdaptiveCabinVadProcessor filters engine hum, suppresses TTS self-trigger, and tracks onset+hangover+end`() {
        val vad = AdaptiveCabinVadProcessor(
            speechMarginAboveNoiseDb = 11.0,
            absoluteMinSpeechDbfs = -42.0,
            minOnsetFrames = 3,
            hangoverFrames = 2,
            initialNoiseFloorDbfs = -54.0
        )

        val emptyEval = vad.processPcm16Frame(ShortArray(0))
        assertEquals(CabinVadTransition.SILENCE_NOISE_FLOOR, emptyEval.transition)
        assertEquals(-96.0, emptyEval.rmsDbfs)
        assertEquals(0.0, vad.computeZeroCrossingRate(ShortArray(1)))

        val digitalZero = ShortArray(320) { 0 }
        assertEquals(-96.0, vad.computeRmsDbfs(digitalZero))

        // Stationary low cabin/engine hum (~ -50 dBFS => amplitude 100) => $0 in silence
        val engineHum = generateSinePcm16(amplitude = 95, frequencyHz = 180.0)
        repeat(10) {
            val res = vad.processPcm16Frame(engineHum)
            assertEquals(CabinVadTransition.SILENCE_NOISE_FLOOR, res.transition)
            assertFalse(res.speechActive)
        }
        assertTrue(vad.noiseFloorDbfs in -55.0..-48.0)

        // Loud DC/subsonic thump with zero crossings == 0 (zcr < 0.015) => rejected as non-speech
        val dcBump = ShortArray(320) { 8000 }
        assertEquals(CabinVadTransition.SILENCE_NOISE_FLOOR, vad.processPcm16Frame(dcBump).transition)

        // High-frequency ultrasonic hiss (nyquist alternating +8000/-8000 => zcr == 1.0 > 0.48) => rejected
        val nyquistHiss = ShortArray(320) { if (it % 2 == 0) 8000 else -8000 }
        assertEquals(CabinVadTransition.SILENCE_NOISE_FLOOR, vad.processPcm16Frame(nyquistHiss).transition)

        // Human voice harmonic frame (~500 Hz, amplitude 4500 => ~ -17 dBFS, zcr ~ 0.062)
        val humanVoice = generateSinePcm16(amplitude = 4_500, frequencyHz = 500.0)

        // When TTS is speaking over car stereo, VAD MUST suppress even loud speech!
        vad.setTtsPlaybackActive(true)
        assertTrue(vad.isTtsMuted)
        val ttsSuppressed = vad.processPcm16Frame(humanVoice)
        assertEquals(CabinVadTransition.TTS_SUPPRESSED, ttsSuppressed.transition)
        assertFalse(ttsSuppressed.speechActive)
        vad.setTtsPlaybackActive(false)
        assertFalse(vad.isTtsMuted)

        // Frame 1 & 2: pre-onset (ignores transient clicks < 3 frames)
        assertEquals(CabinVadTransition.SPEECH_PRE_ONSET, vad.processPcm16Frame(humanVoice).transition)
        assertEquals(CabinVadTransition.SPEECH_PRE_ONSET, vad.processPcm16Frame(humanVoice).transition)

        // Frame 3: SPEECH_STARTED!
        val started = vad.processPcm16Frame(humanVoice)
        assertEquals(CabinVadTransition.SPEECH_STARTED, started.transition)
        assertTrue(started.speechActive)
        assertTrue(vad.isSpeechCurrentlyActive)

        // Frame 4: continuing voice
        val continuing = vad.processPcm16Frame(humanVoice)
        assertEquals(CabinVadTransition.SPEECH_CONTINUING, continuing.transition)

        // Hangover frames (2 silent frames keep speechActive = true across breath pause)
        val hang1 = vad.processPcm16Frame(engineHum)
        assertEquals(CabinVadTransition.SPEECH_CONTINUING, hang1.transition)
        assertTrue(hang1.speechActive)

        val hang2 = vad.processPcm16Frame(engineHum)
        assertEquals(CabinVadTransition.SPEECH_CONTINUING, hang2.transition)
        assertTrue(hang2.speechActive)

        // Next silent frame exhausts hangover => SPEECH_ENDED with exact frame count (4 voice + 2 hangover = 6)
        val ended = vad.processPcm16Frame(engineHum)
        assertEquals(CabinVadTransition.SPEECH_ENDED, ended.transition)
        assertFalse(ended.speechActive)
        assertEquals(6, ended.completedUtteranceFrames)

        vad.reset()
        assertFalse(vad.isSpeechCurrentlyActive)
    }

    @Test
    fun `BG4-02 and BG4-03 executes real loopback HTTP turns preserving reasoningContent and building safety+step speech queue`() = runBlocking {
        val capturedAuthHeaders = CopyOnWriteArrayList<String>()
        val capturedEphemeralHeaders = CopyOnWriteArrayList<String>()
        val capturedBodies = CopyOnWriteArrayList<String>()

        var turnNumber = 0
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        httpServer.createContext("/functions/v1/obdai-copilot") { exchange ->
            capturedAuthHeaders.add(exchange.requestHeaders.getFirst("Authorization").orEmpty())
            capturedEphemeralHeaders.add(exchange.requestHeaders.getFirst("x-obdai-ephemeral-provider-key").orEmpty())
            val reqText = exchange.requestBody.bufferedReader(StandardCharsets.UTF_8).readText()
            capturedBodies.add(reqText)

            val (statusCode, respJson) = when {
                reqText.contains("\"decode_vin_direct\"") -> {
                    200 to """
                        {
                          "status": "ok",
                          "dossier": {
                            "canonicalSignature": "NISSAN_SENTRA_2019_1.8L",
                            "wmiVdsDescriptor": "3N1AB7AP_K",
                            "make": "NISSAN",
                            "model": "SENTRA",
                            "modelYear": 2019,
                            "displacementLiters": 1.8,
                            "cylinders": 4
                          }
                        }
                    """.trimIndent()
                }
                reqText.contains("FORCE_403") -> {
                    403 to """{"error":"TENANT_ACCESS_DENIED"}"""
                }
                else -> {
                    turnNumber += 1
                    if (turnNumber == 1) {
                        200 to """
                            {
                              "status": "ok",
                              "answerText": "Iniciamos diagnóstico del código P0171.",
                              "providerUsed": "minimax",
                              "modelUsed": "MiniMax-M2.5",
                              "visionSupported": false,
                              "toolCallsExecuted": ["manage_two_phase_repair_wizard"],
                              "artifacts": {
                                "latestWizardSnapshot": {
                                  "wizardId": "wiz-001",
                                  "dtcCode": "P0171",
                                  "currentPhase": "phase_1_diagnosis",
                                  "currentStepOrder": 1,
                                  "safetyPrecautions": ["No tocar múltiple caliente"],
                                  "requiredTools": ["Escáner OBD-II"],
                                  "steps": [
                                    {
                                      "stepOrder": 1,
                                      "title": "Prueba de Fuel Trims a 2,500 RPM",
                                      "instructionNatural": "Mantén 2,500 RPM en neutral por 20 segundos.",
                                      "voiceTtsScript": "Paso uno: acelera suavemente a dos mil quinientas revoluciones en neutral.",
                                      "safetyWarning": "Pon freno de mano y transmisión en Parking."
                                    },
                                    {
                                      "stepOrder": 2,
                                      "title": "Inspección de manguera PCV",
                                      "instructionNatural": "Revisa grietas en codo PCV.",
                                      "voiceTtsScript": "Paso dos: revisa visualmente la manguera de la válvula PCV."
                                    }
                                  ]
                                }
                              },
                              "totalUsage": {"promptTokens": 120, "completionTokens": 85, "totalTokens": 205},
                              "truncationContinuations": 0,
                              "updatedMessages": [
                                {"role": "user", "content": "Comenzar diagnóstico"},
                                {"role": "assistant", "content": "Iniciamos diagnóstico del código P0171.", "reasoningContent": "Analizando STFT+LTFT"}
                              ]
                            }
                        """.trimIndent()
                    } else {
                        200 to """
                            {
                              "status": "ok",
                              "answerText": "Excelente, el trim bajó a normal, confirmando fuga de vacío.",
                              "providerUsed": "minimax",
                              "modelUsed": "MiniMax-M2.5",
                              "visionSupported": false,
                              "toolCallsExecuted": ["manage_two_phase_repair_wizard"],
                              "artifacts": {
                                "latestWizardSnapshot": {
                                  "wizardId": "wiz-001",
                                  "dtcCode": "P0171",
                                  "currentPhase": "phase_1_diagnosis",
                                  "currentStepOrder": 2,
                                  "steps": [
                                    {
                                      "stepOrder": 1,
                                      "title": "Prueba de Fuel Trims a 2,500 RPM",
                                      "instructionNatural": "Mantén 2,500 RPM.",
                                      "voiceTtsScript": "Paso uno."
                                    },
                                    {
                                      "stepOrder": 2,
                                      "title": "Inspección de manguera PCV",
                                      "instructionNatural": "Revisa grietas en codo PCV.",
                                      "voiceTtsScript": "Paso dos: revisa visualmente la manguera de la válvula PCV."
                                    }
                                  ]
                                }
                              },
                              "totalUsage": {"promptTokens": 180, "completionTokens": 60, "totalTokens": 240},
                              "truncationContinuations": 0,
                              "updatedMessages": [
                                {"role": "user", "content": "Siguiente"},
                                {"role": "assistant", "content": "Excelente, el trim bajó a normal, confirmando fuga de vacío."}
                              ]
                            }
                        """.trimIndent()
                    }
                }
            }

            val bytes = respJson.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(statusCode, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        httpServer.start()

        try {
            val baseUrl = "http://127.0.0.1:${httpServer.address.port}"
            val client = ObdAiCopilotClient(
                supabaseBaseUrl = baseUrl,
                supabasePublishableKey = "sb_pub_test",
                transport = HttpUrlCopilotTransport()
            )
            val tenantUuid = "11111111-1111-4111-8111-111111111111"

            val dossier = client.decodeVinDirect(tenantUuid, "jwt-token-123", "3n1ab7ap8ky250312")
            assertEquals("NISSAN", dossier.make)
            assertEquals("Bearer jwt-token-123", capturedAuthHeaders.first())

            val coordinator = VoiceTurnCoordinator(
                copilotClient = client,
                liveSnapshotProvider = {
                    LiveTelemetrySnapshot(engineRpm = 780.0, stftBank1Pct = 14.5, ltftBank1Pct = 12.0)
                }
            )

            // Turn 1: User speaks "Comenzar diagnóstico"
            val turn1 = coordinator.submitSpokenUtterance(
                tenantId = tenantUuid,
                bearerAccessToken = "jwt-token-123",
                spokenTranscript = "Comenzar diagnóstico",
                provider = CopilotProviderId.MINIMAX,
                vehicleId = "veh-001",
                detectedDtcId = "dtc-001",
                ephemeralProviderApiKey = "sk-minimax-ephemeral-secret"
            )
            assertEquals("sk-minimax-ephemeral-secret", capturedEphemeralHeaders[1])
            assertTrue(capturedBodies[1].contains("\"stftBank1Pct\":14.5"))
            assertNotNull(turn1.activeWizard)
            assertEquals(1, turn1.activeWizard!!.currentStepOrder)
            assertEquals(3, turn1.speechSegments.size)
            assertTrue(turn1.speechSegments[0].isSafetyAlert)
            assertTrue(turn1.speechSegments[0].textToSpeakEs.contains("Pon freno de mano"))
            assertTrue(turn1.speechSegments[1].textToSpeakEs.contains("Paso uno"))
            assertEquals("Iniciamos diagnóstico del código P0171.", turn1.speechSegments[2].textToSpeakEs)
            assertEquals(2, coordinator.conversationMessagesCount)

            // Turn 2: User speaks "Siguiente" -> sends preserved reasoningContent + activeWizard in request!
            val turn2 = coordinator.submitSpokenUtterance(
                tenantId = tenantUuid,
                bearerAccessToken = "jwt-token-123",
                spokenTranscript = "Siguiente",
                provider = CopilotProviderId.MINIMAX,
                vehicleId = "veh-001"
            )
            assertTrue(capturedBodies[2].contains("\"reasoningContent\":\"Analizando STFT+LTFT\""))
            assertTrue(capturedBodies[2].contains("\"wizardId\":\"wiz-001\""))
            assertEquals(2, turn2.activeWizard!!.currentStepOrder)
            assertEquals(2, turn2.speechSegments.size)
            assertTrue(turn2.speechSegments[0].textToSpeakEs.contains("Paso dos"))

            // Error handling check (403 TENANT_ACCESS_DENIED)
            val err = assertThrows(CopilotEdgeException::class.java) {
                runBlocking {
                    coordinator.submitSpokenUtterance(
                        tenantId = tenantUuid,
                        bearerAccessToken = "jwt-token-123",
                        spokenTranscript = "FORCE_403"
                    )
                }
            }
            assertEquals(403, err.httpStatus)
            assertEquals("TENANT_ACCESS_DENIED", err.errorCode)

            // Validation guards
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { client.decodeVinDirect("bad-id", "jwt", "3N1AB7AP8KY250312") }
            }
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { coordinator.submitSpokenUtterance(tenantUuid, "jwt", "   ") }
            }

            coordinator.attachOrUpdateWizard(
                WizardStateSnapshotPayload(
                    wizardId = "wiz-999",
                    dtcCode = "P0302",
                    currentPhase = "phase_2_repair",
                    currentStepOrder = 9,
                    steps = listOf(WizardStepPayload(1, "T1", "I1", "V1"))
                )
            )
            assertEquals("T1", coordinator.activeWizardSnapshot!!.currentActiveStep()!!.title)
            coordinator.clearConversation()
            assertNull(coordinator.activeWizardSnapshot)
            assertEquals(0, coordinator.conversationMessagesCount)
        } finally {
            httpServer.stop(0)
        }
    }
}
