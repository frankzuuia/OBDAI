package com.frkqr.obdai.engine.protocol

import com.frkqr.obdai.engine.model.Mode06MonitorResult
import kotlin.math.abs

object Mode06Decoder {
    private data class UasidScaling(
        val factor: Double,
        val offset: Double = 0.0,
        val signed: Boolean = false,
        val unit: String
    )

    fun resolveMonitorName(obdMid: Int): String =
        when (obdMid) {
            in 0x01..0x04 -> "Sensor O2 Banco ${((obdMid - 1) / 2) + 1} Sensor ${((obdMid - 1) % 2) + 1}"
            in 0x21..0x24 -> "Eficiencia Catalizador Banco ${obdMid - 0x20}"
            in 0x31..0x34 -> "Monitor Flujo EGR Bloque ${obdMid - 0x30}"
            in 0x3A..0x3D -> "Monitor Fuga EVAP (${ObdProtocolDecoder.toHexByte(obdMid)})"
            0xA1 -> "Monitor General de Misfire"
            in 0xA2..0xAD -> "Conteo Misfire Cilindro ${obdMid - 0xA1}"
            else -> "Monitor OBDMID $${ObdProtocolDecoder.toHexByte(obdMid)}"
        }

    private fun resolveUasidScaling(uasid: Int): UasidScaling =
        when (uasid and 0xFF) {
            0x01 -> UasidScaling(factor = 1.0, unit = "raw")
            0x07 -> UasidScaling(factor = 0.25, unit = "rpm")
            0x0A -> UasidScaling(factor = 0.122, unit = "mV")
            0x0B -> UasidScaling(factor = 0.001, unit = "V")
            0x10 -> UasidScaling(factor = 1.0, unit = "ms")
            0x11 -> UasidScaling(factor = 100.0, unit = "ms")
            0x16 -> UasidScaling(factor = 0.1, offset = -40.0, unit = "°C")
            0x1E -> UasidScaling(factor = 0.0000305, unit = "ratio")
            0x24 -> UasidScaling(factor = 1.0, unit = "eventos")
            0x8A -> UasidScaling(factor = 0.122, signed = true, unit = "mV")
            0x8B -> UasidScaling(factor = 0.001, signed = true, unit = "V")
            0x96 -> UasidScaling(factor = 0.1, signed = true, unit = "°C")
            0xFE -> UasidScaling(factor = 0.01, signed = true, unit = "%")
            else -> UasidScaling(
                factor = 1.0,
                signed = (uasid and 0x80) != 0,
                unit = "unidades"
            )
        }

    private fun scaleWord(hi: Int, lo: Int, scaling: UasidScaling): Double {
        val rawUnsigned = ((hi and 0xFF) shl 8) or (lo and 0xFF)
        val rawNumeric = if (scaling.signed && (rawUnsigned and 0x8000) != 0) {
            rawUnsigned - 0x10000
        } else {
            rawUnsigned
        }
        val scaled = (rawNumeric * scaling.factor) + scaling.offset
        return Math.round(scaled * 1000.0) / 1000.0
    }

    fun decodeMode06Payload(
        payloadBytes: List<Int>,
        ecuHeader: String,
        ecuModuleName: String
    ): List<Mode06MonitorResult> {
        if (payloadBytes.size < 10 || payloadBytes[0] != 0x46) {
            return emptyList()
        }

        val results = ArrayList<Mode06MonitorResult>()
        var idx = 1
        while (idx + 8 < payloadBytes.size) {
            val obdMid = payloadBytes[idx] and 0xFF
            val tid = payloadBytes[idx + 1] and 0xFF
            val uasid = payloadBytes[idx + 2] and 0xFF

            val rawValWord = ((payloadBytes[idx + 3] and 0xFF) shl 8) or (payloadBytes[idx + 4] and 0xFF)
            val rawMinWord = ((payloadBytes[idx + 5] and 0xFF) shl 8) or (payloadBytes[idx + 6] and 0xFF)
            val rawMaxWord = ((payloadBytes[idx + 7] and 0xFF) shl 8) or (payloadBytes[idx + 8] and 0xFF)

            if (tid == 0 && uasid == 0) {
                idx += 9
                continue
            }

            val scaling = resolveUasidScaling(uasid)
            val measured = scaleWord(payloadBytes[idx + 3], payloadBytes[idx + 4], scaling)
            val minLimit = scaleWord(payloadBytes[idx + 5], payloadBytes[idx + 6], scaling)
            val maxLimit = scaleWord(payloadBytes[idx + 7], payloadBytes[idx + 8], scaling)

            val hasMaxBound = rawMaxWord != 0xFFFF || rawMinWord != 0xFFFF
            val effectivePassed = if (!hasMaxBound) {
                true
            } else if (minLimit <= maxLimit) {
                measured in minLimit..maxLimit
            } else {
                measured >= minLimit
            }

            val isMisfireMonitor = obdMid in 0xA1..0xAD
            val span = abs(maxLimit - minLimit)
            val nearThreshold = span > 0.0 && effectivePassed && (
                (maxLimit > 0.0 && (maxLimit - measured) / span < 0.15) ||
                    (minLimit > 0.0 && (measured - minLimit) / span < 0.15)
                )
            val incipientAnomaly = effectivePassed && (
                (isMisfireMonitor && rawValWord > 0 && maxLimit > 0.0) || nearThreshold
                )

            results.add(
                Mode06MonitorResult(
                    ecuHeader = ecuHeader,
                    ecuModuleName = ecuModuleName,
                    obdMidHex = ObdProtocolDecoder.toHexByte(obdMid),
                    monitorName = resolveMonitorName(obdMid),
                    testIdHex = ObdProtocolDecoder.toHexByte(tid),
                    uasidHex = ObdProtocolDecoder.toHexByte(uasid),
                    unitLabel = scaling.unit,
                    measuredValue = measured,
                    minLimit = minLimit,
                    maxLimit = maxLimit,
                    passed = effectivePassed,
                    incipientAnomaly = incipientAnomaly
                )
            )
            idx += 9
        }
        return results
    }
}
