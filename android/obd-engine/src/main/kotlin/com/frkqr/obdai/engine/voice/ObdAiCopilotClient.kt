package com.frkqr.obdai.engine.voice

import com.frkqr.obdai.engine.model.CopilotChatMessage
import com.frkqr.obdai.engine.model.CopilotErrorBody
import com.frkqr.obdai.engine.model.CopilotProviderId
import com.frkqr.obdai.engine.model.CopilotTurnRequest
import com.frkqr.obdai.engine.model.CopilotTurnResponse
import com.frkqr.obdai.engine.model.DecodedPowertrainDossierPayload
import com.frkqr.obdai.engine.model.DirectVinDecodeRequest
import com.frkqr.obdai.engine.model.DirectVinDecodeResponse
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.model.TtsSpeechSegment
import com.frkqr.obdai.engine.model.WizardStateSnapshotPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets

data class CopilotHttpResult(
    val statusCode: Int,
    val responseBody: String
)

interface CopilotHttpTransport {
    suspend fun postEdgeFunctionJson(
        endpointUrl: String,
        bearerAccessToken: String,
        publishableKey: String,
        ephemeralProviderApiKey: String?,
        ephemeralSearchApiKey: String?,
        requestJson: String
    ): CopilotHttpResult
}

class HttpUrlCopilotTransport(
    private val connectTimeoutMs: Int = 12_000,
    private val readTimeoutMs: Int = 60_000
) : CopilotHttpTransport {
    override suspend fun postEdgeFunctionJson(
        endpointUrl: String,
        bearerAccessToken: String,
        publishableKey: String,
        ephemeralProviderApiKey: String?,
        ephemeralSearchApiKey: String?,
        requestJson: String
    ): CopilotHttpResult = withContext(Dispatchers.IO) {
        val conn = (URI.create(endpointUrl).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $bearerAccessToken")
            if (!ephemeralProviderApiKey.isNullOrBlank()) {
                setRequestProperty("x-obdai-ephemeral-provider-key", ephemeralProviderApiKey.trim())
            }
            if (!ephemeralSearchApiKey.isNullOrBlank()) {
                setRequestProperty("x-obdai-ephemeral-search-key", ephemeralSearchApiKey.trim())
            }
        }
        try {
            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(requestJson)
                writer.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            CopilotHttpResult(statusCode = code, responseBody = body)
        } finally {
            conn.disconnect()
        }
    }
}

class CopilotEdgeException(
    val httpStatus: Int,
    val errorCode: String
) : RuntimeException("obdai-copilot HTTP $httpStatus: $errorCode")

class ObdAiCopilotClient(
    supabaseBaseUrl: String,
    private val supabasePublishableKey: String,
    private val transport: CopilotHttpTransport = HttpUrlCopilotTransport(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
) {
    private val edgeEndpoint = "${supabaseBaseUrl.trimEnd('/')}/functions/v1/obdai-copilot"

    suspend fun decodeVinDirect(
        tenantId: String,
        bearerAccessToken: String,
        vin: String
    ): DecodedPowertrainDossierPayload {
        require(tenantId.length == 36) { "Valid 36-char tenantId UUID is required." }
        require(bearerAccessToken.isNotBlank()) { "Authenticated JWT is required." }

        val reqJson = json.encodeToString(
            DirectVinDecodeRequest(
                tenantId = tenantId,
                vin = vin.trim().uppercase()
            )
        )
        val result = transport.postEdgeFunctionJson(
            endpointUrl = edgeEndpoint,
            bearerAccessToken = bearerAccessToken,
            publishableKey = supabasePublishableKey,
            ephemeralProviderApiKey = null,
            ephemeralSearchApiKey = null,
            requestJson = reqJson
        )
        if (result.statusCode !in 200..299) {
            throw parseEdgeError(result)
        }
        return json.decodeFromString<DirectVinDecodeResponse>(result.responseBody).dossier
    }

    suspend fun runCopilotTurn(
        request: CopilotTurnRequest,
        bearerAccessToken: String,
        ephemeralProviderApiKey: String? = null,
        ephemeralSearchApiKey: String? = null
    ): CopilotTurnResponse {
        require(request.tenantId.length == 36) { "Valid 36-char tenantId UUID is required." }
        require(request.userPrompt.isNotBlank()) { "userPrompt cannot be blank." }
        require(bearerAccessToken.isNotBlank()) { "Authenticated JWT is required." }

        val reqJson = json.encodeToString(request)
        val result = transport.postEdgeFunctionJson(
            endpointUrl = edgeEndpoint,
            bearerAccessToken = bearerAccessToken,
            publishableKey = supabasePublishableKey,
            ephemeralProviderApiKey = ephemeralProviderApiKey,
            ephemeralSearchApiKey = ephemeralSearchApiKey,
            requestJson = reqJson
        )
        if (result.statusCode !in 200..299) {
            throw parseEdgeError(result)
        }
        return json.decodeFromString<CopilotTurnResponse>(result.responseBody)
    }

    private fun parseEdgeError(result: CopilotHttpResult): CopilotEdgeException {
        val parsedCode = runCatching {
            json.decodeFromString<CopilotErrorBody>(result.responseBody).error
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP_${result.statusCode}"
        return CopilotEdgeException(result.statusCode, parsedCode)
    }
}

data class CoordinatedVoiceTurnResult(
    val copilotResponse: CopilotTurnResponse,
    val activeWizard: WizardStateSnapshotPayload?,
    val speechSegments: List<TtsSpeechSegment>
)

class VoiceTurnCoordinator(
    private val copilotClient: ObdAiCopilotClient,
    private val liveSnapshotProvider: suspend () -> LiveTelemetrySnapshot? = { null },
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
) {
    private val turnMutex = Mutex()
    private var history: List<CopilotChatMessage> = emptyList()
    private var currentWizard: WizardStateSnapshotPayload? = null
    private var utteranceSeq: Long = 0L

    val activeWizardSnapshot: WizardStateSnapshotPayload?
        get() = currentWizard

    val conversationMessagesCount: Int
        get() = history.size

    fun attachOrUpdateWizard(wizard: WizardStateSnapshotPayload?) {
        currentWizard = wizard
    }

    fun clearConversation() {
        history = emptyList()
        currentWizard = null
    }

    suspend fun submitSpokenUtterance(
        tenantId: String,
        bearerAccessToken: String,
        spokenTranscript: String,
        provider: CopilotProviderId = CopilotProviderId.GEMINI,
        model: String? = null,
        vehicleId: String? = null,
        detectedDtcId: String? = null,
        ephemeralProviderApiKey: String? = null,
        ephemeralSearchApiKey: String? = null
    ): CoordinatedVoiceTurnResult = turnMutex.withLock {
        val cleanedTranscript = spokenTranscript.trim()
        require(cleanedTranscript.isNotEmpty()) { "Spoken transcript cannot be empty." }

        val previousWizard = currentWizard
        val liveSnap = liveSnapshotProvider()
        val telemetryContextObj: JsonObject = buildJsonObject {
            put("interactionChannel", JsonPrimitive("voice"))
            if (vehicleId != null) put("vehicleId", JsonPrimitive(vehicleId))
            if (detectedDtcId != null) put("detectedDtcId", JsonPrimitive(detectedDtcId))
            if (liveSnap != null) {
                put("liveSnapshot", json.encodeToJsonElement(liveSnap))
            }
            if (previousWizard != null) {
                put("activeWizard", json.encodeToJsonElement(previousWizard))
            }
        }

        val response = copilotClient.runCopilotTurn(
            request = CopilotTurnRequest(
                tenantId = tenantId,
                provider = provider,
                model = model,
                vehicleId = vehicleId,
                userPrompt = cleanedTranscript,
                telemetryContext = telemetryContextObj,
                conversationHistory = history
            ),
            bearerAccessToken = bearerAccessToken,
            ephemeralProviderApiKey = ephemeralProviderApiKey,
            ephemeralSearchApiKey = ephemeralSearchApiKey
        )

        if (response.updatedMessages.isNotEmpty()) {
            history = response.updatedMessages
        }

        val updatedWizard = response.artifacts.latestWizardSnapshot
        if (updatedWizard != null) {
            currentWizard = updatedWizard
        }

        val segments = buildSpeechQueue(
            previousWizard = previousWizard,
            updatedWizard = updatedWizard,
            answerText = response.answerText
        )

        CoordinatedVoiceTurnResult(
            copilotResponse = response,
            activeWizard = currentWizard,
            speechSegments = segments
        )
    }

    private fun buildSpeechQueue(
        previousWizard: WizardStateSnapshotPayload?,
        updatedWizard: WizardStateSnapshotPayload?,
        answerText: String
    ): List<TtsSpeechSegment> {
        val segments = ArrayList<TtsSpeechSegment>()
        val wizardStepChanged = updatedWizard != null && (
            previousWizard == null ||
                previousWizard.wizardId != updatedWizard.wizardId ||
                previousWizard.currentPhase != updatedWizard.currentPhase ||
                previousWizard.currentStepOrder != updatedWizard.currentStepOrder
            )

        if (wizardStepChanged) {
            val activeStep = updatedWizard.currentActiveStep()
            val safety = activeStep?.safetyWarning?.trim().orEmpty()
            if (safety.isNotEmpty()) {
                utteranceSeq += 1
                segments.add(
                    TtsSpeechSegment(
                        utteranceId = "obdai-safety-$utteranceSeq",
                        textToSpeakEs = "Atención de seguridad: $safety",
                        isSafetyAlert = true
                    )
                )
            }

            val stepVoice = activeStep?.voiceTtsScript?.trim().orEmpty()
            if (stepVoice.isNotEmpty()) {
                utteranceSeq += 1
                segments.add(
                    TtsSpeechSegment(
                        utteranceId = "obdai-step-$utteranceSeq",
                        textToSpeakEs = stepVoice,
                        isSafetyAlert = false
                    )
                )
            }
        }

        val cleanAnswer = answerText.trim()
        if (cleanAnswer.isNotEmpty() && segments.none { it.textToSpeakEs == cleanAnswer }) {
            utteranceSeq += 1
            segments.add(
                TtsSpeechSegment(
                    utteranceId = "obdai-reply-$utteranceSeq",
                    textToSpeakEs = cleanAnswer,
                    isSafetyAlert = false
                )
            )
        }

        return segments
    }
}
