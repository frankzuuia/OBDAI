package com.frkqr.obdai.engine.scanner

import com.frkqr.obdai.engine.fingerprint.ScannerProfiler
import com.frkqr.obdai.engine.model.DerivedScanPhysics
import com.frkqr.obdai.engine.model.DtcCategory
import com.frkqr.obdai.engine.model.FullVehicleScanReport
import com.frkqr.obdai.engine.model.IgnitionType
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.model.Mode02FreezeFrameSnapshot
import com.frkqr.obdai.engine.model.Mode06MonitorResult
import com.frkqr.obdai.engine.model.ReadinessSummary
import com.frkqr.obdai.engine.physics.AutomotiveThermodynamics
import com.frkqr.obdai.engine.physics.ChargingSystemSample
import com.frkqr.obdai.engine.physics.OperatingRegimeInput
import com.frkqr.obdai.engine.physics.VolumetricEfficiencyInput
import com.frkqr.obdai.engine.protocol.Mode06Decoder
import com.frkqr.obdai.engine.protocol.ObdProtocolDecoder
import com.frkqr.obdai.engine.protocol.ReassembledEcuMessage
import com.frkqr.obdai.engine.transport.ObdCommandSession

data class ScanVehicleContext(
    val displacementLiters: Double = 2.0,
    val hasSmartAlternatorBms: Boolean = false
)

class FullVehicleScanOrchestrator(
    private val session: ObdCommandSession
) {
    private val defaultMode06Mids = listOf("01", "21", "A1", "A2", "A3", "A4", "A5")

    suspend fun runFullDiagnosticSweep(
        context: ScanVehicleContext = ScanVehicleContext()
    ): FullVehicleScanReport {
        val headersSeen = LinkedHashSet<String>()

        suspend fun queryDemux(command: String): List<ReassembledEcuMessage> {
            val resp = session.execute(command)
            if (!resp.isPositive) return emptyList()
            val msgs = ObdProtocolDecoder.demultiplexIsoTpCanLines(resp.lines)
            for (msg in msgs) {
                headersSeen.add(msg.ecuHeader)
            }
            return msgs
        }

        val supportedPids = LinkedHashSet<String>()
        for ((cmd, baseOffset) in listOf("0100" to 0x00, "0120" to 0x20, "0140" to 0x40)) {
            val msgs = queryDemux(cmd)
            for (m in msgs) {
                supportedPids.addAll(ObdProtocolDecoder.decodeSupportedPidsBitmap(m.payloadBytes, baseOffset))
            }
        }

        val vin = queryDemux("0902")
            .firstNotNullOfOrNull { ObdProtocolDecoder.decodeMode09AsciiString(it.payloadBytes, 0x02) }
        val calId = queryDemux("0904")
            .firstNotNullOfOrNull { ObdProtocolDecoder.decodeMode09AsciiString(it.payloadBytes, 0x04) }

        val readiness = queryDemux("0101").firstOrNull { it.payloadBytes.size >= 6 && it.payloadBytes[0] == 0x41 }
            ?.let {
                ObdProtocolDecoder.decodePid0101Readiness(
                    it.payloadBytes[2],
                    it.payloadBytes[3],
                    it.payloadBytes[4],
                    it.payloadBytes[5]
                )
            } ?: ReadinessSummary(
            milCheckEngineOn = false,
            ecuReportedDtcCount = 0,
            ignitionType = IgnitionType.SPARK_GASOLINE,
            supportedMonitorsCount = 0,
            incompleteMonitors = emptyList()
        )

        val pin16Volts = ScannerProfiler.parseAtRvVoltage(session.execute("ATRV").lines)

        suspend fun readPidScalar(pid: Int): Double? {
            val hexPid = ObdProtocolDecoder.toHexByte(pid)
            if (supportedPids.isNotEmpty() && hexPid !in supportedPids) return null
            val msg = queryDemux("01$hexPid")
                .firstOrNull { it.payloadBytes.size >= 3 && it.payloadBytes[0] == 0x41 && it.payloadBytes[1] == pid }
                ?: return null
            return ObdProtocolDecoder.decodeLivePidScalar(pid, msg.payloadBytes.subList(2, msg.payloadBytes.size))
        }

        val closedLoop = queryDemux("0103")
            .firstOrNull { it.payloadBytes.size >= 3 && it.payloadBytes[0] == 0x41 && it.payloadBytes[1] == 0x03 }
            ?.let { (it.payloadBytes[2] and 0x02) != 0 } ?: false

        val snapshot = LiveTelemetrySnapshot(
            engineRpm = readPidScalar(0x0C) ?: 0.0,
            vehicleSpeedKmh = readPidScalar(0x0D) ?: 0.0,
            coolantTempC = readPidScalar(0x05) ?: 25.0,
            intakeAirTempC = readPidScalar(0x0F) ?: 25.0,
            mapKpa = readPidScalar(0x0B) ?: 100.0,
            mafGramsPerSec = readPidScalar(0x10) ?: 0.0,
            throttlePositionPct = readPidScalar(0x11) ?: 0.0,
            calculatedLoadPct = readPidScalar(0x04) ?: 0.0,
            stftBank1Pct = readPidScalar(0x06) ?: 0.0,
            ltftBank1Pct = readPidScalar(0x07) ?: 0.0,
            stftBank2Pct = readPidScalar(0x08),
            ltftBank2Pct = readPidScalar(0x09),
            closedLoopActive = closedLoop,
            pin16BatteryVoltage = pin16Volts,
            ecuModuleVoltagePid42 = readPidScalar(0x42),
            pid31KmSinceClear = readPidScalar(0x31)?.toInt(),
            pid4dMinutesMilOn = readPidScalar(0x4D)?.toInt(),
            pid4eMinutesSinceClear = readPidScalar(0x4E)?.toInt()
        )

        val freezeTriggerDtc = queryDemux("020200")
            .firstOrNull { it.payloadBytes.size >= 5 && it.payloadBytes[0] == 0x42 && it.payloadBytes[1] == 0x02 }
            ?.let { ObdProtocolDecoder.decodeSaeJ2012TwoByteDtc(it.payloadBytes[3], it.payloadBytes[4])?.code }

        val freezeFrame = if (freezeTriggerDtc != null) {
            val ffCoolant = queryDemux("020500")
                .firstOrNull { it.payloadBytes.size >= 4 && it.payloadBytes[0] == 0x42 && it.payloadBytes[1] == 0x05 }
                ?.let { ObdProtocolDecoder.decodeLivePidScalar(0x05, listOf(it.payloadBytes[3])) }
            val ffRpm = queryDemux("020C00")
                .firstOrNull { it.payloadBytes.size >= 5 && it.payloadBytes[0] == 0x42 && it.payloadBytes[1] == 0x0C }
                ?.let { ObdProtocolDecoder.decodeLivePidScalar(0x0C, listOf(it.payloadBytes[3], it.payloadBytes[4])) }
            val ffSpeed = queryDemux("020D00")
                .firstOrNull { it.payloadBytes.size >= 4 && it.payloadBytes[0] == 0x42 && it.payloadBytes[1] == 0x0D }
                ?.let { ObdProtocolDecoder.decodeLivePidScalar(0x0D, listOf(it.payloadBytes[3])) }
            Mode02FreezeFrameSnapshot(
                triggerDtcCode = freezeTriggerDtc,
                coolantTempC = ffCoolant,
                engineRpm = ffRpm,
                vehicleSpeedKmh = ffSpeed
            )
        } else {
            null
        }

        val activeMode03 = queryDemux("03").flatMap { msg ->
            ObdProtocolDecoder.decodeModeDtcPayload(
                payloadBytes = msg.payloadBytes,
                expectedPositiveServiceByte = 0x43,
                ecuHeader = msg.ecuHeader,
                ecuModuleName = msg.ecuModuleName,
                category = DtcCategory.MODE_03_ACTIVE,
                freezeFrame = freezeFrame
            )
        }

        val pendingMode07 = queryDemux("07").flatMap { msg ->
            ObdProtocolDecoder.decodeModeDtcPayload(
                payloadBytes = msg.payloadBytes,
                expectedPositiveServiceByte = 0x47,
                ecuHeader = msg.ecuHeader,
                ecuModuleName = msg.ecuModuleName,
                category = DtcCategory.MODE_07_PENDING
            )
        }

        val permanentMode0A = queryDemux("0A").flatMap { msg ->
            ObdProtocolDecoder.decodeModeDtcPayload(
                payloadBytes = msg.payloadBytes,
                expectedPositiveServiceByte = 0x4A,
                ecuHeader = msg.ecuHeader,
                ecuModuleName = msg.ecuModuleName,
                category = DtcCategory.MODE_0A_PERMANENT
            )
        }

        val udsExtended = queryDemux("1902AF").flatMap { msg ->
            ObdProtocolDecoder.decodeUdsService19Payload(
                payloadBytes = msg.payloadBytes,
                ecuHeader = msg.ecuHeader,
                ecuModuleName = msg.ecuModuleName
            )
        }

        val mode06Results = ArrayList<Mode06MonitorResult>()
        for (mid in defaultMode06Mids) {
            for (msg in queryDemux("06$mid")) {
                mode06Results.addAll(
                    Mode06Decoder.decodeMode06Payload(
                        payloadBytes = msg.payloadBytes,
                        ecuHeader = msg.ecuHeader,
                        ecuModuleName = msg.ecuModuleName
                    )
                )
            }
        }

        val regime = AutomotiveThermodynamics.classifyEngineOperatingRegime(
            OperatingRegimeInput(
                engineRpm = snapshot.engineRpm,
                throttlePositionPct = snapshot.throttlePositionPct,
                coolantTempC = snapshot.coolantTempC,
                vehicleSpeedKmh = snapshot.vehicleSpeedKmh,
                closedLoopActive = snapshot.closedLoopActive
            )
        )

        val vePct = AutomotiveThermodynamics.computeVolumetricEfficiencyPct(
            VolumetricEfficiencyInput(
                mafGramsPerSec = snapshot.mafGramsPerSec,
                mapKpa = snapshot.mapKpa,
                intakeAirTempC = snapshot.intakeAirTempC,
                engineRpm = snapshot.engineRpm,
                displacementLiters = context.displacementLiters
            )
        )

        val charging = AutomotiveThermodynamics.evaluateChargingSystemPhysics(
            ChargingSystemSample(
                engineRpm = snapshot.engineRpm,
                pin16Voltage = snapshot.pin16BatteryVoltage ?: 12.6,
                pid42EcuModuleVoltage = snapshot.ecuModuleVoltagePid42,
                hasSmartAlternatorBms = context.hasSmartAlternatorBms,
                sustainedSecondsBelowThreshold = 0
            )
        )

        val usedCarAudit = ObdProtocolDecoder.evaluateUsedCarAuditVector(
            pid31KmSinceClear = snapshot.pid31KmSinceClear,
            incompleteMonitorsCount = readiness.incompleteMonitors.size,
            permanentDtcsCount = permanentMode0A.size,
            activeDtcsCount = activeMode03.size,
            milCheckEngineOn = readiness.milCheckEngineOn
        )

        return FullVehicleScanReport(
            vin = vin,
            calibrationId = calId,
            supportedPidsHex = supportedPids.toList(),
            rawEcuHeadersSeen = headersSeen.toList(),
            operatingRegime = regime,
            readiness = readiness,
            liveSnapshot = snapshot,
            freezeFrame = freezeFrame,
            activeDtcsMode03 = activeMode03,
            pendingDtcsMode07 = pendingMode07,
            permanentDtcsMode0A = permanentMode0A,
            udsExtendedDtcs = udsExtended,
            mode06Monitors = mode06Results,
            derivedPhysics = DerivedScanPhysics(
                volumetricEfficiencyPct = vePct,
                harnessVoltageDropVolts = charging.harnessVoltageDropVolts,
                chargingUnderLoadConfirmedFault = charging.chargingUnderLoadConfirmedFault,
                smartAlternatorNormalEconomyWindow = charging.smartAlternatorNormalEconomyWindow,
                usedCarAudit = usedCarAudit
            )
        )
    }
}
