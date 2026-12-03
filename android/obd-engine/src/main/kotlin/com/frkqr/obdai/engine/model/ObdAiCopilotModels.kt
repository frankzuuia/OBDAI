package com.frkqr.obdai.engine.model

import com.frkqr.obdai.engine.model.UrgencyLevel
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
enum class CopilotProviderId {
    @SerialName("gemini")
    GEMINI,

    @SerialName("claude")
    CLAUDE,

    @SerialName("openai")
    OPENAI,

    @SerialName("deepseek")
    DEEPSEEK,

    @SerialName("qwen")
    QWEN,

    @SerialName("minimax")
    MINIMAX,

    @SerialName("openrouter")
    OPENROUTER
}

@Serializable
data class CopilotToolCallWire(
    val id: String,
    val name: String,
    val argumentsJson: String
)

@Serializable
data class CopilotVisionAttachment(
    val mimeType: String,
    val base64Data: String
)

@Serializable
data class CopilotChatMessage(
    val role: String,
    val content: String? = null,
    val reasoningContent: String? = null,
    val extraContent: JsonObject? = null,
    val toolCalls: List<CopilotToolCallWire>? = null,
    val toolCallId: String? = null,
    val toolName: String? = null,
    val images: List<CopilotVisionAttachment>? = null
)

@Serializable
data class WizardStepPayload(
    val stepOrder: Int,
    val title: String,
    val instructionNatural: String,
    val voiceTtsScript: String,
    val safetyWarning: String? = null,
    val expectedSensorCheck: JsonObject? = null
)

@Serializable
data class WizardStateSnapshotPayload(
    val wizardId: String,
    val dtcCode: String,
    val currentPhase: String,
    val currentStepOrder: Int,
    val confirmedRootCause: String? = null,
    val safetyPrecautions: List<String> = emptyList(),
    val requiredTools: List<String> = emptyList(),
    val steps: List<WizardStepPayload> = emptyList()
) {
    fun currentActiveStep(): WizardStepPayload? =
        steps.firstOrNull { it.stepOrder == currentStepOrder } ?: steps.firstOrNull()
}

@Serializable
data class DtcExplanationModalPayload(
    val dtcCode: String,
    val plainMeaningEs: String,
    val rootCausesInThisEngineEs: List<String> = emptyList(),
    val sensorCorrelationEs: String,
    val urgency: UrgencyLevel = UrgencyLevel.CAUTION_SERVICE_SOON,
    val canKeepDrivingGuidanceEs: String,
    val optionalReferenceVideoUrl: String? = null
)

@Serializable
data class Mode04ConfirmationGatePayload(
    val allowedToPromptUser: Boolean,
    val blockReasons: List<String> = emptyList(),
    val engineRpm: Double,
    val ignitionKoeo: Boolean,
    val permanentDtcsUnremovableByScanner: List<String> = emptyList(),
    val readinessResetWarningEs: String,
    val requiresExplicitHumanTap: Boolean = true
)

@Serializable
data class DecodedPowertrainDossierPayload(
    val canonicalSignature: String,
    val wmiVdsDescriptor: String,
    val make: String,
    val model: String,
    val modelYear: Int,
    val engineCode: String? = null,
    val displacementLiters: Double? = null,
    val cylinders: Int? = null,
    val aspiration: String = "naturally_aspirated",
    val ignitionType: String = "spark_gasoline"
)

@Serializable
data class CopilotSideEffectArtifacts(
    val decodedDossier: DecodedPowertrainDossierPayload? = null,
    val latestModalExplanation: DtcExplanationModalPayload? = null,
    val latestWizardSnapshot: WizardStateSnapshotPayload? = null,
    val mode04GatePayload: Mode04ConfirmationGatePayload? = null,
    val latestPhysicsVector: JsonObject? = null
)

@Serializable
data class CopilotTokenUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val totalTokens: Int = 0
)

@Serializable
data class CopilotTurnRequest(
    val tenantId: String,
    val provider: CopilotProviderId = CopilotProviderId.GEMINI,
    val model: String? = null,
    val locale: String = "es-MX",
    val vehicleId: String? = null,
    val userPrompt: String,
    val telemetryContext: JsonObject? = null,
    val conversationHistory: List<CopilotChatMessage> = emptyList(),
    val images: List<CopilotVisionAttachment>? = null
)

@Serializable
data class CopilotTurnResponse(
    val status: String = "ok",
    val answerText: String,
    val providerUsed: CopilotProviderId,
    val modelUsed: String,
    val visionSupported: Boolean = false,
    val toolCallsExecuted: List<String> = emptyList(),
    val artifacts: CopilotSideEffectArtifacts = CopilotSideEffectArtifacts(),
    val totalUsage: CopilotTokenUsage = CopilotTokenUsage(),
    val truncationContinuations: Int = 0,
    val updatedMessages: List<CopilotChatMessage> = emptyList()
)

@Serializable
data class DirectVinDecodeRequest(
    val tenantId: String,
    val mode: String = "decode_vin_direct",
    val vin: String
)

@Serializable
data class DirectVinDecodeResponse(
    val status: String = "ok",
    val dossier: DecodedPowertrainDossierPayload
)

@Serializable
data class TtsSpeechSegment(
    val utteranceId: String,
    val textToSpeakEs: String,
    val isSafetyAlert: Boolean = false
)

@Serializable
data class CopilotErrorBody(
    val error: String = "UNKNOWN_COPILOT_ERROR",
    val details: JsonElement? = null
)
