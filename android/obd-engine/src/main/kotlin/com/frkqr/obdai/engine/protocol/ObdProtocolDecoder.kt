package com.frkqr.obdai.engine.protocol

import com.frkqr.obdai.engine.model.DetectedFaultRecord
import com.frkqr.obdai.engine.model.DtcCategory
import com.frkqr.obdai.engine.model.IgnitionType
import com.frkqr.obdai.engine.model.Mode02FreezeFrameSnapshot
import com.frkqr.obdai.engine.model.ReadinessSummary
import com.frkqr.obdai.engine.model.SystemDomain
import com.frkqr.obdai.engine.model.UrgencyLevel
import com.frkqr.obdai.engine.model.UsedCarAuditVector

data class DecodedSaeJ2012Dtc(
    val code: String,
    val systemDomain: SystemDomain,
    val isManufacturerSpecific: Boolean,
    val rawHex: String
)

data class DecodedUdsDtc(
    val code: String,
    val baseCode: String,
    val systemDomain: SystemDomain,
    val isManufacturerSpecific: Boolean,
    val rawHex: String,
    val failureTypeByteHex: String,
    val statusMask: Int,
    val testFailed: Boolean,
    val pendingDtc: Boolean,
    val confirmedDtc: Boolean,
    val warningIndicatorRequested: Boolean
)

data class ReassembledEcuMessage(
    val ecuHeader: String,
    val ecuModuleName: String,
    val payloadBytes: List<Int>
)

object ObdProtocolDecoder {
    private val SYSTEM_LETTERS = listOf('P', 'C', 'B', 'U')

    fun toHexByte(value: Int): String =
        (value and 0xFF).toString(16).uppercase().padStart(2, '0')

    fun parseHexBytes(hexPayload: String): List<Int> {
        val compact = StringBuilder(hexPayload.length)
        for (ch in hexPayload) {
            val upper = ch.uppercaseChar()
            if ((upper in '0'..'9') || (upper in 'A'..'F')) {
                compact.append(upper)
            }
        }
        val bytes = ArrayList<Int>(compact.length / 2)
        var index = 0
        while (index + 1 < compact.length) {
            val byteVal = compact.substring(index, index + 2).toInt(16)
            bytes.add(byteVal)
            index += 2
        }
        return bytes
    }

    fun resolveStandardCanEcuName(ecuHeader: String): String =
        when (ecuHeader.uppercase()) {
            "7E8", "18DAF110" -> "ECM Motor"
            "7E9", "18DAF118" -> "TCM Transmisión"
            "7EA", "18DAF128" -> "Módulo Híbrido / Chasis"
            else -> "ECU ${ecuHeader.uppercase()}"
        }

    fun decodeSaeJ2012TwoByteDtc(highByte: Int, lowByte: Int): DecodedSaeJ2012Dtc? {
        val hi = highByte and 0xFF
        val lo = lowByte and 0xFF
        if (hi == 0 && lo == 0) return null

        val sysIndex = (hi ushr 6) and 0x03
        val secondDigit = (hi ushr 4) and 0x03
        val thirdNibble = (hi and 0x0F).toString(16).uppercase()
        val lowHex = toHexByte(lo)
        val letter = SYSTEM_LETTERS[sysIndex]

        val domain = when (letter) {
            'P' -> SystemDomain.POWERTRAIN
            'C' -> SystemDomain.CHASSIS
            'B' -> SystemDomain.BODY
            else -> SystemDomain.NETWORK
        }

        return DecodedSaeJ2012Dtc(
            code = "$letter$secondDigit$thirdNibble$lowHex",
            systemDomain = domain,
            isManufacturerSpecific = secondDigit == 1 || secondDigit == 3,
            rawHex = "${toHexByte(hi)}$lowHex"
        )
    }

    fun classifyDefaultDtcUrgency(code: String, category: DtcCategory): UrgencyLevel {
        val upper = code.uppercase()
        if (upper.startsWith("P030") || upper == "P0217" || upper == "P0520" || upper == "P0524") {
            return if (category == DtcCategory.MODE_03_ACTIVE) {
                UrgencyLevel.CRITICAL_STOP_NOW
            } else {
                UrgencyLevel.HIGH_LIMIT_LOAD
            }
        }
        if (upper.startsWith("U00") || upper.startsWith("U01") || upper.startsWith("P07")) {
            return UrgencyLevel.HIGH_LIMIT_LOAD
        }
        return if (category == DtcCategory.MODE_07_PENDING) {
            UrgencyLevel.SAFE_MONITOR
        } else {
            UrgencyLevel.CAUTION_SERVICE_SOON
        }
    }

    fun decodeModeDtcPayload(
        payloadBytes: List<Int>,
        expectedPositiveServiceByte: Int,
        ecuHeader: String,
        ecuModuleName: String,
        category: DtcCategory,
        freezeFrame: Mode02FreezeFrameSnapshot? = null
    ): List<DetectedFaultRecord> {
        if (payloadBytes.isEmpty() || payloadBytes[0] != expectedPositiveServiceByte) {
            return emptyList()
        }

        val dataStartIndex = if (payloadBytes.size >= 2 && (payloadBytes.size - 2) % 2 == 0) {
            2
        } else {
            1
        }

        val records = mutableListOf<DetectedFaultRecord>()
        var idx = dataStartIndex
        while (idx + 1 < payloadBytes.size) {
            val decoded = decodeSaeJ2012TwoByteDtc(payloadBytes[idx], payloadBytes[idx + 1])
            if (decoded != null) {
                val attachedFreeze = if (
                    freezeFrame != null &&
                    category == DtcCategory.MODE_03_ACTIVE &&
                    (freezeFrame.triggerDtcCode == null || freezeFrame.triggerDtcCode == decoded.code)
                ) {
                    freezeFrame
                } else {
                    null
                }
                records.add(
                    DetectedFaultRecord(
                        ecuAddress = ecuHeader,
                        ecuModuleName = ecuModuleName,
                        code = decoded.code,
                        rawHex = decoded.rawHex,
                        category = category,
                        systemDomain = decoded.systemDomain,
                        isManufacturerSpecific = decoded.isManufacturerSpecific,
                        urgency = classifyDefaultDtcUrgency(decoded.code, category),
                        mode02FreezeFrame = attachedFreeze
                    )
                )
            }
            idx += 2
        }
        return records
    }

    fun decodeUdsService19Dtc(
        dtcHigh: Int,
        dtcMiddle: Int,
        dtcLowFtb: Int,
        statusByte: Int
    ): DecodedUdsDtc? {
        val base = decodeSaeJ2012TwoByteDtc(dtcHigh, dtcMiddle) ?: return null
        val ftbHex = toHexByte(dtcLowFtb)
        val status = statusByte and 0xFF
        return DecodedUdsDtc(
            code = "${base.code}-$ftbHex",
            baseCode = base.code,
            systemDomain = base.systemDomain,
            isManufacturerSpecific = base.isManufacturerSpecific,
            rawHex = "${base.rawHex}$ftbHex",
            failureTypeByteHex = ftbHex,
            statusMask = status,
            testFailed = (status and 0x01) != 0,
            pendingDtc = (status and 0x04) != 0,
            confirmedDtc = (status and 0x08) != 0,
            warningIndicatorRequested = (status and 0x80) != 0
        )
    }

    fun decodeUdsService19Payload(
        payloadBytes: List<Int>,
        ecuHeader: String,
        ecuModuleName: String
    ): List<DetectedFaultRecord> {
        if (payloadBytes.size < 7 || payloadBytes[0] != 0x59 || payloadBytes[1] != 0x02) {
            return emptyList()
        }
        val records = mutableListOf<DetectedFaultRecord>()
        var idx = 3
        while (idx + 3 < payloadBytes.size) {
            val uds = decodeUdsService19Dtc(
                payloadBytes[idx],
                payloadBytes[idx + 1],
                payloadBytes[idx + 2],
                payloadBytes[idx + 3]
            )
            if (uds != null) {
                val urgency = when {
                    uds.warningIndicatorRequested && uds.testFailed ->
                        classifyDefaultDtcUrgency(uds.baseCode, DtcCategory.MODE_03_ACTIVE)
                    uds.confirmedDtc -> UrgencyLevel.CAUTION_SERVICE_SOON
                    else -> UrgencyLevel.SAFE_MONITOR
                }
                records.add(
                    DetectedFaultRecord(
                        ecuAddress = ecuHeader,
                        ecuModuleName = ecuModuleName,
                        code = uds.code,
                        rawHex = uds.rawHex,
                        category = DtcCategory.UDS_0X19_EXTENDED,
                        systemDomain = uds.systemDomain,
                        isManufacturerSpecific = uds.isManufacturerSpecific,
                        urgency = urgency,
                        failureTypeByteHex = uds.failureTypeByteHex,
                        udsStatusMask = uds.statusMask
                    )
                )
            }
            idx += 4
        }
        return records
    }

    fun demultiplexIsoTpCanLines(rawLines: List<String>): List<ReassembledEcuMessage> {
        class EcuAssemblyState {
            var expectedLength: Int = 0
            val buffer = ArrayList<Int>()
            val completedPayloads = ArrayList<List<Int>>()
        }

        val states = LinkedHashMap<String, EcuAssemblyState>()

        for (rawLine in rawLines) {
            val trimmed = rawLine.trim().uppercase()
            if (trimmed.length < 5) continue

            val firstSpace = trimmed.indexOf(' ')
            val header: String
            val rest: String
            if (firstSpace == 3 || firstSpace == 8) {
                header = trimmed.substring(0, firstSpace)
                rest = trimmed.substring(firstSpace + 1)
            } else if (trimmed.startsWith("18DA") && trimmed.length >= 10) {
                header = trimmed.substring(0, 8)
                rest = trimmed.substring(8)
            } else if (trimmed.length >= 5 && isHexPrefix(trimmed, 3)) {
                header = trimmed.substring(0, 3)
                rest = trimmed.substring(3)
            } else {
                continue
            }

            if (!isHexPrefix(header, header.length)) continue

            val frameBytes = parseHexBytes(rest)
            if (frameBytes.isEmpty()) continue

            val state = states.getOrPut(header) { EcuAssemblyState() }
            val pciByte = frameBytes[0]
            val frameType = (pciByte ushr 4) and 0x0F

            when (frameType) {
                0 -> {
                    val sfLen = pciByte and 0x0F
                    if (sfLen > 0 && frameBytes.size >= 1 + sfLen) {
                        state.completedPayloads.add(frameBytes.subList(1, 1 + sfLen).toList())
                    }
                }
                1 -> {
                    if (frameBytes.size >= 2) {
                        val totalLen = ((pciByte and 0x0F) shl 8) or frameBytes[1]
                        if (totalLen in 1..4095) {
                            state.expectedLength = totalLen
                            state.buffer.clear()
                            state.buffer.addAll(frameBytes.subList(2, frameBytes.size))
                        }
                    }
                }
                2 -> {
                    if (state.expectedLength > 0 && frameBytes.size >= 2) {
                        val remaining = state.expectedLength - state.buffer.size
                        val endExclusive = minOf(frameBytes.size, 1 + remaining)
                        if (endExclusive > 1) {
                            state.buffer.addAll(frameBytes.subList(1, endExclusive))
                        }
                        if (state.buffer.size >= state.expectedLength) {
                            state.completedPayloads.add(state.buffer.subList(0, state.expectedLength).toList())
                            state.expectedLength = 0
                            state.buffer.clear()
                        }
                    }
                }
            }
        }

        val results = ArrayList<ReassembledEcuMessage>()
        for ((ecuHeader, state) in states) {
            for (payload in state.completedPayloads) {
                results.add(
                    ReassembledEcuMessage(
                        ecuHeader = ecuHeader,
                        ecuModuleName = resolveStandardCanEcuName(ecuHeader),
                        payloadBytes = payload
                    )
                )
            }
        }
        return results
    }

    private fun isHexPrefix(text: String, count: Int): Boolean {
        if (text.length < count) return false
        for (i in 0 until count) {
            val ch = text[i]
            if (!((ch in '0'..'9') || (ch in 'A'..'F'))) return false
        }
        return true
    }

    fun decodeSupportedPidsBitmap(payloadBytes: List<Int>, basePidOffset: Int): List<String> {
        if (payloadBytes.size < 6 || payloadBytes[0] != 0x41) return emptyList()
        val supported = ArrayList<String>()
        for (byteIndex in 0 until 4) {
            val maskByte = payloadBytes[2 + byteIndex] and 0xFF
            for (bit in 0 until 8) {
                val bitSet = (maskByte and (1 shl (7 - bit))) != 0
                if (bitSet) {
                    val pidNumber = basePidOffset + (byteIndex * 8) + bit + 1
                    supported.add(toHexByte(pidNumber))
                }
            }
        }
        return supported
    }

    fun decodeMode09AsciiString(payloadBytes: List<Int>, expectedInfoType: Int): String? {
        if (payloadBytes.size < 4 || payloadBytes[0] != 0x49 || payloadBytes[1] != expectedInfoType) {
            return null
        }
        val sb = StringBuilder()
        for (i in 3 until payloadBytes.size) {
            val b = payloadBytes[i] and 0xFF
            if (b in 33..126) {
                sb.append(b.toChar())
            }
        }
        val value = sb.toString().trim()
        return value.takeIf { it.isNotEmpty() }
    }

    fun decodePid0101Readiness(byteA: Int, byteB: Int, byteC: Int, byteD: Int): ReadinessSummary {
        val milCheckEngineOn = (byteA and 0x80) != 0
        val ecuReportedDtcCount = byteA and 0x7F
        val isCompressionDiesel = (byteB and 0x08) != 0
        val ignitionType = if (isCompressionDiesel) {
            IgnitionType.COMPRESSION_DIESEL
        } else {
            IgnitionType.SPARK_GASOLINE
        }

        val incomplete = ArrayList<String>()
        var supportedCount = 0

        val continuousDefs = listOf(
            Triple(0x01, 0x10, "misfire"),
            Triple(0x02, 0x20, "fuel_system"),
            Triple(0x04, 0x40, "comprehensive_components")
        )

        for ((availBit, incBit, name) in continuousDefs) {
            if ((byteB and availBit) != 0) {
                supportedCount += 1
                if ((byteB and incBit) != 0) incomplete.add(name)
            }
        }

        val nonContinuousDefs = if (isCompressionDiesel) {
            listOf(
                Triple(0x01, 0x01, "nmhc_catalyst"),
                Triple(0x02, 0x02, "nox_scr_aftertreatment"),
                Triple(0x08, 0x08, "boost_pressure"),
                Triple(0x20, 0x20, "exhaust_gas_sensor"),
                Triple(0x40, 0x40, "pm_filter_dpf"),
                Triple(0x80, 0x80, "egr_vvt_system")
            )
        } else {
            listOf(
                Triple(0x01, 0x01, "catalyst"),
                Triple(0x02, 0x02, "heated_catalyst"),
                Triple(0x04, 0x04, "evaporative_system"),
                Triple(0x08, 0x08, "secondary_air_system"),
                Triple(0x20, 0x20, "oxygen_sensor"),
                Triple(0x40, 0x40, "oxygen_sensor_heater"),
                Triple(0x80, 0x80, "egr_vvt_system")
            )
        }

        for ((availMask, incMask, name) in nonContinuousDefs) {
            if ((byteC and availMask) != 0) {
                supportedCount += 1
                if ((byteD and incMask) != 0) incomplete.add(name)
            }
        }

        return ReadinessSummary(
            milCheckEngineOn = milCheckEngineOn,
            ecuReportedDtcCount = ecuReportedDtcCount,
            ignitionType = ignitionType,
            supportedMonitorsCount = supportedCount,
            incompleteMonitors = incomplete
        )
    }

    fun decodeLivePidScalar(pid: Int, dataBytes: List<Int>): Double? {
        if (dataBytes.isEmpty()) return null
        val a = dataBytes[0] and 0xFF
        val b = if (dataBytes.size >= 2) dataBytes[1] and 0xFF else 0

        return when (pid) {
            0x04, 0x11 -> round2((a * 100.0) / 255.0)
            0x05, 0x0F -> (a - 40).toDouble()
            0x06, 0x07, 0x08, 0x09 -> round2(((a - 128) * 100.0) / 128.0)
            0x0B, 0x0D -> a.toDouble()
            0x0C -> if (dataBytes.size >= 2) round2(((a * 256) + b) / 4.0) else null
            0x10 -> if (dataBytes.size >= 2) round2(((a * 256) + b) / 100.0) else null
            0x31, 0x4D, 0x4E -> if (dataBytes.size >= 2) ((a * 256) + b).toDouble() else null
            0x42 -> if (dataBytes.size >= 2) round2(((a * 256) + b) / 1000.0) else null
            else -> null
        }
    }

    fun evaluateUsedCarAuditVector(
        pid31KmSinceClear: Int?,
        incompleteMonitorsCount: Int,
        permanentDtcsCount: Int,
        activeDtcsCount: Int,
        milCheckEngineOn: Boolean
    ): UsedCarAuditVector {
        val recentClearSuspected =
            !milCheckEngineOn &&
                ((pid31KmSinceClear != null && pid31KmSinceClear < 80 && incompleteMonitorsCount >= 2) ||
                    incompleteMonitorsCount >= 3)

        val hiddenPermanentFaultDetected = !milCheckEngineOn && permanentDtcsCount > 0

        return UsedCarAuditVector(
            pid31KmSinceClear = pid31KmSinceClear,
            incompleteMonitorsCount = incompleteMonitorsCount,
            permanentDtcsCount = permanentDtcsCount,
            activeDtcsCount = activeDtcsCount,
            milCheckEngineOn = milCheckEngineOn,
            recentClearSuspected = recentClearSuspected,
            hiddenPermanentFaultDetected = hiddenPermanentFaultDetected
        )
    }

    private fun round2(value: Double): Double = Math.round(value * 100.0) / 100.0
}
