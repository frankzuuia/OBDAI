package com.frkqr.obdai

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.frkqr.obdai.data.local.ObdAiOfflineDatabase
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.voice.AdaptiveCabinVadProcessor
import com.frkqr.obdai.engine.voice.CopilotHttpResult
import com.frkqr.obdai.engine.voice.CopilotHttpTransport
import com.frkqr.obdai.engine.voice.ObdAiCopilotClient
import com.frkqr.obdai.service.CabinCopilotLifecycleStatus
import com.frkqr.obdai.service.CabinRuntimeDependencyRegistry
import com.frkqr.obdai.service.CopilotCabinForegroundService
import com.frkqr.obdai.sync.OfflineFirstDiagnosticRepository
import com.frkqr.obdai.voice.CabinAudioFocusAndTtsController
import com.frkqr.obdai.voice.HandsFreeVoiceCaptureEngine
import com.frkqr.obdai.voice.TtsSpeechEnginePort
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CabinForegroundServiceAndAudioIntegrationTest {

    private lateinit var context: Context
    private lateinit var db: ObdAiOfflineDatabase
    private lateinit var repository: OfflineFirstDiagnosticRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = ObdAiOfflineDatabase.buildInMemoryForTesting(context)
        repository = OfflineFirstDiagnosticRepository(db)
        CabinRuntimeDependencyRegistry.resetOverrides()
    }

    @After
    fun tearDown() {
        CabinRuntimeDependencyRegistry.resetOverrides()
        db.close()
    }

    @Test
    fun `BG4-04 BG4-05 BG4-06 runs screen-locked ForegroundService with WakeLock, AudioFocus ducking, steering-wheel toggle, and Room Wizard persistence`(): Unit = runBlocking {
        val spokenTexts = CopyOnWriteArrayList<String>()
        val vadMutedStatesObservedDuringSpeech = CopyOnWriteArrayList<Boolean>()

        var serviceRef: CopilotCabinForegroundService? = null

        val deterministicTts = object : TtsSpeechEnginePort {
            override suspend fun speakUtteranceAndAwait(utteranceId: String, textEs: String): Boolean {
                spokenTexts.add(textEs)
                serviceRef?.let { vadMutedStatesObservedDuringSpeech.add(it.vadProcessor.isTtsMuted) }
                return true
            }

            override fun stopSpeaking() = Unit
            override fun shutdown() = Unit
        }

        val edgeTransport = object : CopilotHttpTransport {
            override suspend fun postEdgeFunctionJson(
                endpointUrl: String,
                bearerAccessToken: String,
                publishableKey: String,
                ephemeralProviderApiKey: String?,
                ephemeralSearchApiKey: String?,
                requestJson: String
            ): CopilotHttpResult {
                return CopilotHttpResult(
                    statusCode = 200,
                    responseBody = """
                        {
                          "status": "ok",
                          "answerText": "Confirmado en cabina con pantalla bloqueada.",
                          "providerUsed": "gemini",
                          "modelUsed": "gemini-2.5-flash",
                          "visionSupported": true,
                          "toolCallsExecuted": ["manage_two_phase_repair_wizard"],
                          "artifacts": {
                            "latestWizardSnapshot": {
                              "wizardId": "wiz-cabin-77",
                              "dtcCode": "P0302",
                              "currentPhase": "phase_1_diagnosis",
                              "currentStepOrder": 1,
                              "steps": [
                                {
                                  "stepOrder": 1,
                                  "title": "Intercambio de bobina cilindro 2",
                                  "instructionNatural": "Apaga motor e intercambia bobina 2 con 1.",
                                  "voiceTtsScript": "Paso uno: con el motor apagado intercambia la bobina dos con la uno.",
                                  "safetyWarning": "Asegúrate de que el switch esté apagado."
                                }
                              ]
                            }
                          },
                          "totalUsage": {"promptTokens": 100, "completionTokens": 50, "totalTokens": 150},
                          "truncationContinuations": 0,
                          "updatedMessages": []
                        }
                    """.trimIndent()
                )
            }
        }

        val tenantAlfa = "11111111-1111-4111-8111-111111111111"
        val tenantBeta = "22222222-2222-4222-8222-222222222222"

        CabinRuntimeDependencyRegistry.customTtsEngine = deterministicTts
        CabinRuntimeDependencyRegistry.customOfflineRepository = repository
        CabinRuntimeDependencyRegistry.liveSnapshotProvider = {
            LiveTelemetrySnapshot(engineRpm = 820.0, coolantTempC = 89.0)
        }
        CabinRuntimeDependencyRegistry.customCopilotClient = ObdAiCopilotClient(
            supabaseBaseUrl = "https://tdshpcooogbflmsrpojr.supabase.co",
            supabasePublishableKey = "sb_pub_test",
            transport = edgeTransport
        )

        val startIntent = Intent(context, CopilotCabinForegroundService::class.java).apply {
            action = CopilotCabinForegroundService.ACTION_START_CABIN_COPILOT
            putExtra(CopilotCabinForegroundService.EXTRA_TENANT_ID, tenantAlfa)
            putExtra(CopilotCabinForegroundService.EXTRA_BEARER_TOKEN, "jwt-alfa")
            putExtra(CopilotCabinForegroundService.EXTRA_SUPABASE_URL, "https://tdshpcooogbflmsrpojr.supabase.co")
            putExtra(CopilotCabinForegroundService.EXTRA_PUBLISHABLE_KEY, "sb_pub_test")
            putExtra(CopilotCabinForegroundService.EXTRA_VEHICLE_ID, "veh-sentra-01")
        }

        val controller = Robolectric.buildService(CopilotCabinForegroundService::class.java, startIntent)
        val service = controller.create().startCommand(0, 1).get()
        serviceRef = service

        // 1. Verify PARTIAL_WAKE_LOCK held & LISTENING_SCREEN_LOCK_READY state
        assertEquals(CabinCopilotLifecycleStatus.LISTENING_SCREEN_LOCK_READY, service.uiState.value.status)
        assertTrue(service.uiState.value.wakeLockHeld)

        // 2. Dispatch spoken turn while screen is locked
        val speakIntent = Intent(context, CopilotCabinForegroundService::class.java).apply {
            action = CopilotCabinForegroundService.ACTION_SUBMIT_SPOKEN_TEXT
            putExtra(CopilotCabinForegroundService.EXTRA_SPOKEN_TRANSCRIPT, "Dame indicaciones para reparar el P0302")
        }
        service.onStartCommand(speakIntent, 0, 2)

        // Pump Robolectric MainLooper while Room's background executor completes
        repeat(40) {
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (spokenTexts.size >= 3) return@repeat
            Thread.sleep(15L)
        }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(3, spokenTexts.size)
        assertTrue(spokenTexts[0].contains("Atención de seguridad"))
        assertTrue(spokenTexts[1].contains("Paso uno"))
        assertTrue(vadMutedStatesObservedDuringSpeech.all { it })
        assertFalse(service.vadProcessor.isTtsMuted)

        // 3. Verify Wizard persisted in Room for tenantAlfa and isolated from tenantBeta
        val savedWizardAlfa = db.wizardSessionDao().findWizardForTenant(tenantAlfa, "wiz-cabin-77")
        assertNotNull(savedWizardAlfa)
        assertEquals("P0302", savedWizardAlfa!!.dtcCode)
        assertTrue(db.wizardSessionDao().listWizardsForTenant(tenantBeta).isEmpty())

        // 4. Verify steering-wheel / notification Play-Pause toggle
        service.toggleHandsFreeListening()
        assertEquals(CabinCopilotLifecycleStatus.PAUSED_MUTED, service.uiState.value.status)
        service.toggleHandsFreeListening()
        assertEquals(CabinCopilotLifecycleStatus.LISTENING_SCREEN_LOCK_READY, service.uiState.value.status)

        // 5. Verify clean stop releases WakeLock
        service.stopCabinCopilotAndSelf()
        assertEquals(CabinCopilotLifecycleStatus.STOPPED, service.uiState.value.status)
        assertFalse(service.uiState.value.wakeLockHeld)
        controller.destroy()
    }

    @Test
    fun `BG4-01 and BG4-05 verifies HandsFreeVoiceCaptureEngine $0 silence gating and AudioFocus ducking restoration`(): Unit = runBlocking {
        val vad = AdaptiveCabinVadProcessor(minOnsetFrames = 2)
        val transcribed = CopyOnWriteArrayList<String>()
        var sttInvocations = 0

        val engine = HandsFreeVoiceCaptureEngine(
            vadProcessor = vad,
            speechTranscriber = {
                sttInvocations += 1
                "Siguiente paso"
            },
            onUtteranceTranscribed = { transcribed.add(it) }
        )

        // Feed 5 frames of engine hum => 0 STT calls ($0 spent!)
        val quietHum = ShortArray(320) { i -> (sin(2.0 * PI * 150.0 * i / 16000.0) * 80).toInt().toShort() }
        repeat(5) { engine.ingestSyntheticPcmFrameForTesting(quietHum) }
        assertEquals(0, sttInvocations)

        // Feed 2 frames of clear human voice => triggers exactly 1 STT capture!
        val voice = ShortArray(320) { i -> (sin(2.0 * PI * 480.0 * i / 16000.0) * 5000).toInt().toShort() }
        engine.ingestSyntheticPcmFrameForTesting(voice)
        engine.ingestSyntheticPcmFrameForTesting(voice)
        assertEquals(1, sttInvocations)
        assertEquals(listOf("Siguiente paso"), transcribed)

        // Verify CabinAudioFocusAndTtsController repeatLastBatch & focus abandonment
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val ttsCtrl = CabinAudioFocusAndTtsController(
            audioManager = audioMgr,
            vadProcessor = vad,
            ttsEngine = object : TtsSpeechEnginePort {
                override suspend fun speakUtteranceAndAwait(utteranceId: String, textEs: String): Boolean = true
                override fun stopSpeaking() = Unit
                override fun shutdown() = Unit
            }
        )
        assertEquals(
            1,
            ttsCtrl.speakSegmentsWithDucking(
                listOf(com.frkqr.obdai.engine.model.TtsSpeechSegment("u1", "Motor a temperatura normal"))
            )
        )
        assertFalse(ttsCtrl.isDuckingActive)
        assertEquals(1, ttsCtrl.repeatLastBatch())
        ttsCtrl.shutdown()
        engine.stopAndRelease()
    }
}
