package com.frkqr.obdai.engine.clear

import com.frkqr.obdai.engine.model.DtcCategory
import com.frkqr.obdai.engine.model.FullVehicleScanReport
import com.frkqr.obdai.engine.protocol.ObdProtocolDecoder
import com.frkqr.obdai.engine.scanner.FullVehicleScanOrchestrator
import com.frkqr.obdai.engine.scanner.ScanVehicleContext
import com.frkqr.obdai.engine.transport.ObdCommandSession
import kotlinx.serialization.Serializable

@Serializable
data class Mode04ClearSafetyRequest(
    val engineRpm: Double,
    val ignitionKoeo: Boolean,
    val userAcknowledgedReadinessReset: Boolean,
    val preClearSnapshotCaptured: Boolean
)

@Serializable
data class Mode04ClearGateResult(
    val allowed: Boolean,
    val blockReasons: List<String>
)

@Serializable
data class ClearProtocolCommandKind(
    val commandHex: String
) {
    companion object {
        val OBD_MODE_04 = ClearProtocolCommandKind("04")
        val UDS_14FFFFFF = ClearProtocolCommandKind("14FFFFFF")
    }
}

@Serializable
data class DtcClearExecutionResult(
    val clearedSuccessfully: Boolean,
    val gateResult: Mode04ClearGateResult,
    val clearProtocolCommand: String,
    val verifiedLiveRpmAtClear: Double,
    val ecuPositiveResponseRaw: String?,
    val clearedDtcCodes: List<String>,
    val permanentDtcsRemaining: List<String>,
    val relatchedDtcsImmediately: List<String>,
    val postClearScanReport: FullVehicleScanReport?
)

class SafeDtcClearCoordinator(
    private val session: ObdCommandSession,
    private val scanOrchestrator: FullVehicleScanOrchestrator
) {
    companion object {
        fun validateSafetyGate(req: Mode04ClearSafetyRequest): Mode04ClearGateResult {
            val reasons = ArrayList<String>()
            if (!req.ignitionKoeo) {
                reasons.add("IGNITION_KOEO_REQUIRED")
            }
            if (req.engineRpm > 0.0) {
                reasons.add("ENGINE_MUST_BE_OFF_RPM_ZERO")
            }
            if (!req.userAcknowledgedReadinessReset) {
                reasons.add("EXPLICIT_USER_READINESS_CONFIRMATION_REQUIRED")
            }
            if (!req.preClearSnapshotCaptured) {
                reasons.add("PRE_CLEAR_FORENSIC_SNAPSHOT_REQUIRED")
            }
            return Mode04ClearGateResult(
                allowed = reasons.isEmpty(),
                blockReasons = reasons
            )
        }
    }

    suspend fun executeAuditedClear(
        preClearReport: FullVehicleScanReport,
        ignitionKoeoVerified: Boolean,
        userAcknowledgedReadinessReset: Boolean,
        preClearSnapshotPersisted: Boolean,
        useUds14Clear: Boolean = false,
        vehicleContext: ScanVehicleContext = ScanVehicleContext()
    ): DtcClearExecutionResult {
        val liveRpmResp = session.execute("010C")
        val liveRpm = if (liveRpmResp.isPositive) {
            ObdProtocolDecoder.demultiplexIsoTpCanLines(liveRpmResp.lines)
                .firstOrNull { it.payloadBytes.size >= 4 && it.payloadBytes[0] == 0x41 && it.payloadBytes[1] == 0x0C }
                ?.let { ObdProtocolDecoder.decodeLivePidScalar(0x0C, listOf(it.payloadBytes[2], it.payloadBytes[3])) }
                ?: preClearReport.liveSnapshot.engineRpm
        } else {
            preClearReport.liveSnapshot.engineRpm
        }

        val gate = validateSafetyGate(
            Mode04ClearSafetyRequest(
                engineRpm = liveRpm,
                ignitionKoeo = ignitionKoeoVerified,
                userAcknowledgedReadinessReset = userAcknowledgedReadinessReset,
                preClearSnapshotCaptured = preClearSnapshotPersisted
            )
        )

        val commandString = if (useUds14Clear) "14FFFFFF" else "04"
        if (!gate.allowed) {
            return DtcClearExecutionResult(
                clearedSuccessfully = false,
                gateResult = gate,
                clearProtocolCommand = commandString,
                verifiedLiveRpmAtClear = liveRpm,
                ecuPositiveResponseRaw = null,
                clearedDtcCodes = emptyList(),
                permanentDtcsRemaining = preClearReport.permanentDtcsMode0A.map { it.code }.distinct(),
                relatchedDtcsImmediately = emptyList(),
                postClearScanReport = null
            )
        }

        val expectedPositiveByte = if (useUds14Clear) 0x54 else 0x44
        val clearResp = session.execute(commandString, timeoutMs = 4_000L)
        val demuxClear = ObdProtocolDecoder.demultiplexIsoTpCanLines(clearResp.lines)
        val positiveConfirmed = clearResp.isPositive && (
            demuxClear.any { it.payloadBytes.isNotEmpty() && it.payloadBytes[0] == expectedPositiveByte } ||
                clearResp.lines.any { it.startsWith(ObdProtocolDecoder.toHexByte(expectedPositiveByte)) }
            )

        if (!positiveConfirmed) {
            return DtcClearExecutionResult(
                clearedSuccessfully = false,
                gateResult = gate,
                clearProtocolCommand = commandString,
                verifiedLiveRpmAtClear = liveRpm,
                ecuPositiveResponseRaw = clearResp.lines.joinToString(" | ").ifEmpty { null },
                clearedDtcCodes = emptyList(),
                permanentDtcsRemaining = preClearReport.permanentDtcsMode0A.map { it.code }.distinct(),
                relatchedDtcsImmediately = emptyList(),
                postClearScanReport = null
            )
        }

        val postScan = scanOrchestrator.runFullDiagnosticSweep(vehicleContext)
        val preClearMutableSet = (preClearReport.activeDtcsMode03 + preClearReport.pendingDtcsMode07)
            .map { it.code }
            .toSet()
        val postRelatchedSet = (postScan.activeDtcsMode03 + postScan.pendingDtcsMode07)
            .filter { it.category == DtcCategory.MODE_03_ACTIVE || it.category == DtcCategory.MODE_07_PENDING }
            .map { it.code }
            .toSet()

        val clearedCodes = preClearMutableSet.subtract(postRelatchedSet).sorted()
        val relatchedCodes = postRelatchedSet.sorted()
        val permanentRemaining = postScan.permanentDtcsMode0A.map { it.code }.distinct().sorted()

        return DtcClearExecutionResult(
            clearedSuccessfully = true,
            gateResult = gate,
            clearProtocolCommand = commandString,
            verifiedLiveRpmAtClear = liveRpm,
            ecuPositiveResponseRaw = clearResp.lines.joinToString(" | "),
            clearedDtcCodes = clearedCodes,
            permanentDtcsRemaining = permanentRemaining,
            relatchedDtcsImmediately = relatchedCodes,
            postClearScanReport = postScan
        )
    }
}
