package com.frkqr.obdai.engine.fingerprint

import com.frkqr.obdai.engine.model.GattServiceDescriptor
import com.frkqr.obdai.engine.model.HandshakeProbeEvidence
import com.frkqr.obdai.engine.model.ResolvedBleUartPipe
import com.frkqr.obdai.engine.model.ScannerChipsetFamily
import com.frkqr.obdai.engine.model.ScannerExecutionProfile
import com.frkqr.obdai.engine.transport.ObdCommandSession

data class KnownBleObdProfile(
    val profileName: String,
    val serviceUuid: String,
    val rxNotifyUuid: String,
    val txWriteUuid: String
)

object ScannerProfiler {
    val KNOWN_BLE_OBD_PROFILES: List<KnownBleObdProfile> = listOf(
        KnownBleObdProfile(
            profileName = "OBD_FFF0_VEEPEAK_OBDLINK_CX_CARISTA",
            serviceUuid = "0000fff0-0000-1000-8000-00805f9b34fb",
            rxNotifyUuid = "0000fff1-0000-1000-8000-00805f9b34fb",
            txWriteUuid = "0000fff2-0000-1000-8000-00805f9b34fb"
        ),
        KnownBleObdProfile(
            profileName = "OBD_FFF0_REVERSED_TX_FFF1_RX_FFF2",
            serviceUuid = "0000fff0-0000-1000-8000-00805f9b34fb",
            rxNotifyUuid = "0000fff2-0000-1000-8000-00805f9b34fb",
            txWriteUuid = "0000fff1-0000-1000-8000-00805f9b34fb"
        ),
        KnownBleObdProfile(
            profileName = "OBD_FFE0_HM10_VIECAR_KONNWEI",
            serviceUuid = "0000ffe0-0000-1000-8000-00805f9b34fb",
            rxNotifyUuid = "0000ffe1-0000-1000-8000-00805f9b34fb",
            txWriteUuid = "0000ffe1-0000-1000-8000-00805f9b34fb"
        ),
        KnownBleObdProfile(
            profileName = "VLINKER_IOS_VLINK_UNIFIED",
            serviceUuid = "e7810a71-73ae-499d-8c15-faa9aef0c3f2",
            rxNotifyUuid = "bef8d6c9-9c21-4c9e-b632-bd58c1009f9f",
            txWriteUuid = "bef8d6c9-9c21-4c9e-b632-bd58c1009f9f"
        ),
        KnownBleObdProfile(
            profileName = "MICROCHIP_ISSC_TRANSPARENT_UART",
            serviceUuid = "49535343-fe7d-4ae5-8fa9-9fafd205e455",
            rxNotifyUuid = "49535343-1e4d-4bd9-ba61-23c647249616",
            txWriteUuid = "49535343-8841-43f4-a8d4-ecbe34729bb3"
        ),
        KnownBleObdProfile(
            profileName = "NORDIC_UART_SERVICE_NUS",
            serviceUuid = "6e400001-b5a3-f393-e0a9-e50e24dcca9e",
            rxNotifyUuid = "6e400003-b5a3-f393-e0a9-e50e24dcca9e",
            txWriteUuid = "6e400002-b5a3-f393-e0a9-e50e24dcca9e"
        ),
        KnownBleObdProfile(
            profileName = "VENDOR_18F0_SERIAL_BRIDGE",
            serviceUuid = "000018f0-0000-1000-8000-00805f9b34fb",
            rxNotifyUuid = "00002af0-0000-1000-8000-00805f9b34fb",
            txWriteUuid = "00002af1-0000-1000-8000-00805f9b34fb"
        )
    )

    private val STANDARD_BLUETOOTH_SIG_SERVICES: Set<String> = setOf(
        "00001800-0000-1000-8000-00805f9b34fb",
        "00001801-0000-1000-8000-00805f9b34fb",
        "0000180a-0000-1000-8000-00805f9b34fb",
        "0000180f-0000-1000-8000-00805f9b34fb"
    )

    fun normalizeBleUuid(uuid: String): String {
        val lower = uuid.trim().lowercase()
        return if (lower.length == 4) {
            "0000$lower-0000-1000-8000-00805f9b34fb"
        } else {
            lower
        }
    }

    fun resolveUniversalBleObdPipe(
        discoveredServices: List<GattServiceDescriptor>
    ): ResolvedBleUartPipe? {
        for (known in KNOWN_BLE_OBD_PROFILES) {
            val svc = discoveredServices.firstOrNull {
                normalizeBleUuid(it.serviceUuid) == known.serviceUuid
            } ?: continue

            val rx = svc.characteristics.firstOrNull {
                normalizeBleUuid(it.uuid) == known.rxNotifyUuid && (it.canNotify || it.canIndicate)
            }
            val tx = svc.characteristics.firstOrNull {
                normalizeBleUuid(it.uuid) == known.txWriteUuid && (it.canWrite || it.canWriteWithoutResponse)
            }
            if (rx != null && tx != null) {
                return ResolvedBleUartPipe(
                    profileName = known.profileName,
                    serviceUuid = known.serviceUuid,
                    rxNotifyUuid = normalizeBleUuid(rx.uuid),
                    txWriteUuid = normalizeBleUuid(tx.uuid),
                    preferWriteWithoutResponse = tx.canWriteWithoutResponse && !tx.canWrite,
                    discoveryMethod = "known_vendor_profile"
                )
            }
        }

        for (svc in discoveredServices) {
            val normSvc = normalizeBleUuid(svc.serviceUuid)
            if (normSvc in STANDARD_BLUETOOTH_SIG_SERVICES) continue

            val notifyChar = svc.characteristics.firstOrNull { it.canNotify || it.canIndicate }
            val writeChar = svc.characteristics.firstOrNull { it.canWrite || it.canWriteWithoutResponse }
            if (notifyChar != null && writeChar != null) {
                return ResolvedBleUartPipe(
                    profileName = "UNIVERSAL_HEURISTIC_GATT_UART",
                    serviceUuid = normSvc,
                    rxNotifyUuid = normalizeBleUuid(notifyChar.uuid),
                    txWriteUuid = normalizeBleUuid(writeChar.uuid),
                    preferWriteWithoutResponse = writeChar.canWriteWithoutResponse && !writeChar.canWrite,
                    discoveryMethod = "heuristic_gatt_probe"
                )
            }
        }

        return null
    }

    fun buildScannerExecutionProfile(probe: HandshakeProbeEvidence): ScannerExecutionProfile {
        val ati = probe.atiResponse.trim().uppercase()
        val sti = (probe.stiResponse ?: "").trim().uppercase()
        val vti = (probe.vtiResponse ?: "").trim().uppercase()

        if (sti.startsWith("STN")) {
            return ScannerExecutionProfile(
                chipsetFamily = ScannerChipsetFamily.STN1110_STN2120,
                isSuspectV21Clone = false,
                useSpacesOff = probe.ats0Accepted,
                useHeadersOn = true,
                useLongFrames = true,
                adaptiveTimingMode = 2,
                optimalTimeoutHex = "19",
                firmwareIdRaw = sti,
                pin16VoltageVolts = probe.pin16VoltageVolts
            )
        }

        if (vti.contains("VLINKER") || vti.contains("MIC33")) {
            return ScannerExecutionProfile(
                chipsetFamily = ScannerChipsetFamily.MIC3322_VLINKER,
                isSuspectV21Clone = false,
                useSpacesOff = probe.ats0Accepted,
                useHeadersOn = true,
                useLongFrames = true,
                adaptiveTimingMode = 2,
                optimalTimeoutHex = "19",
                firmwareIdRaw = vti,
                pin16VoltageVolts = probe.pin16VoltageVolts
            )
        }

        val reportsV21 = ati.contains("ELM327 V2.1")
        if (reportsV21 || !probe.ats0Accepted || !probe.atalAccepted) {
            return ScannerExecutionProfile(
                chipsetFamily = ScannerChipsetFamily.ELM327_V21_CLONE,
                isSuspectV21Clone = true,
                useSpacesOff = false,
                useHeadersOn = probe.ath1Accepted,
                useLongFrames = probe.atalAccepted,
                adaptiveTimingMode = 0,
                optimalTimeoutHex = "64",
                firmwareIdRaw = ati,
                pin16VoltageVolts = probe.pin16VoltageVolts
            )
        }

        if (ati.contains("ELM327 V1.5")) {
            return ScannerExecutionProfile(
                chipsetFamily = ScannerChipsetFamily.ELM327_V15_COMPAT,
                isSuspectV21Clone = false,
                useSpacesOff = true,
                useHeadersOn = probe.ath1Accepted,
                useLongFrames = true,
                adaptiveTimingMode = 1,
                optimalTimeoutHex = "32",
                firmwareIdRaw = ati,
                pin16VoltageVolts = probe.pin16VoltageVolts
            )
        }

        if (ati.contains("ELM327")) {
            return ScannerExecutionProfile(
                chipsetFamily = ScannerChipsetFamily.ELM327_GENUINE,
                isSuspectV21Clone = false,
                useSpacesOff = true,
                useHeadersOn = true,
                useLongFrames = true,
                adaptiveTimingMode = 1,
                optimalTimeoutHex = "32",
                firmwareIdRaw = ati,
                pin16VoltageVolts = probe.pin16VoltageVolts
            )
        }

        return ScannerExecutionProfile(
            chipsetFamily = ScannerChipsetFamily.UNKNOWN,
            isSuspectV21Clone = false,
            useSpacesOff = probe.ats0Accepted,
            useHeadersOn = probe.ath1Accepted,
            useLongFrames = probe.atalAccepted,
            adaptiveTimingMode = 1,
            optimalTimeoutHex = "4B",
            firmwareIdRaw = ati,
            pin16VoltageVolts = probe.pin16VoltageVolts
        )
    }

    fun parseAtRvVoltage(rawLines: List<String>): Double? {
        for (line in rawLines) {
            val numeric = StringBuilder()
            var dotSeen = false
            for (ch in line) {
                if (ch in '0'..'9') {
                    numeric.append(ch)
                } else if (ch == '.' && !dotSeen && numeric.isNotEmpty()) {
                    numeric.append(ch)
                    dotSeen = true
                } else if (numeric.isNotEmpty()) {
                    break
                }
            }
            val parsed = numeric.toString().toDoubleOrNull()
            if (parsed != null && parsed in 5.0..36.0) {
                return Math.round(parsed * 100.0) / 100.0
            }
        }
        return null
    }
}

class ScannerHandshakeOrchestrator(
    private val session: ObdCommandSession
) {
    suspend fun initializeAndFingerprint(preferredProtocolCode: String = "0"): ScannerExecutionProfile {
        session.execute("ATZ", timeoutMs = 3_000L)
        session.execute("ATE0")
        session.execute("ATL0")

        val atiResp = session.execute("ATI")
        val stiResp = session.execute("STI")
        val vtiResp = session.execute("VTI")
        val atrvResp = session.execute("ATRV")

        val ath1Resp = session.execute("ATH1")
        val ats0Resp = session.execute("ATS0")
        val atalResp = session.execute("ATAL")

        val probe = HandshakeProbeEvidence(
            atiResponse = atiResp.lines.firstOrNull() ?: "",
            stiResponse = stiResp.lines.firstOrNull()?.takeIf { stiResp.isPositive },
            vtiResponse = vtiResp.lines.firstOrNull()?.takeIf { vtiResp.isPositive },
            ats0Accepted = ats0Resp.isPositive && ats0Resp.lines.any { it.contains("OK") },
            ath1Accepted = ath1Resp.isPositive && ath1Resp.lines.any { it.contains("OK") },
            atalAccepted = atalResp.isPositive && atalResp.lines.any { it.contains("OK") },
            pin16VoltageVolts = ScannerProfiler.parseAtRvVoltage(atrvResp.lines)
        )

        val profile = ScannerProfiler.buildScannerExecutionProfile(probe)

        if (!profile.useSpacesOff) {
            session.execute("ATS1")
        }
        session.execute("ATAT${profile.adaptiveTimingMode}")
        session.execute("ATST${profile.optimalTimeoutHex}")
        session.execute("ATSP$preferredProtocolCode")

        return profile
    }
}
