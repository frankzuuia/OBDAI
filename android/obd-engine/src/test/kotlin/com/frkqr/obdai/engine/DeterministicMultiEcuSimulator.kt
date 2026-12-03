package com.frkqr.obdai.engine

import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.frkqr.obdai.engine.transport.ObdByteTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class DeterministicMultiEcuSimulator(
    override val transportKind: ScannerTransportKind = ScannerTransportKind.BLE_GATT,
    override val hardwareAddress: String = "AA:BB:CC:11:22:33",
    var adapterIdentity: String = "ELM327 v1.5",
    var stiIdentity: String? = null,
    var vtiIdentity: String? = null,
    var rejectAts0AndAtal: Boolean = false,
    var pin16VoltageText: String = "14.1V",
    var liveEngineRpm: Int = 0,
    var isCompressionDiesel: Boolean = false,
    var hardFaultRelatchesAfterClear: Boolean = false
) : ObdByteTransport {

    private val connected = AtomicBoolean(false)
    private val inFlightCommands = AtomicInteger(0)
    var maxConcurrentInFlightSeen: Int = 0
        private set

    val sentCommands = CopyOnWriteArrayList<String>()
    val customOverrides = HashMap<String, String>()
    var simulateTimeoutOnCommand: String? = null
    var simulateInfiniteFloodOnCommand: String? = null

    private var clearedState = false
    private val simScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _incomingChunks = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.SUSPEND
    )
    override val incomingChunks: Flow<ByteArray> = _incomingChunks.asSharedFlow()

    override val isConnected: Boolean
        get() = connected.get()

    override suspend fun connect() {
        connected.set(true)
    }

    override suspend fun write(bytes: ByteArray) {
        val concurrent = inFlightCommands.incrementAndGet()
        if (concurrent > maxConcurrentInFlightSeen) {
            maxConcurrentInFlightSeen = concurrent
        }

        val cmd = String(bytes, StandardCharsets.US_ASCII).trim().uppercase()
        sentCommands.add(cmd)

        simScope.launch {
            try {
                kotlinx.coroutines.yield()
                if (simulateTimeoutOnCommand == cmd) {
                    return@launch
                }
                if (simulateInfiniteFloodOnCommand == cmd) {
                    val block = "7E806410C0FA00000\r".repeat(600).toByteArray(StandardCharsets.US_ASCII)
                    _incomingChunks.emit(block)
                    return@launch
                }

                val fullReply = customOverrides[cmd] ?: buildStandardEcuReply(cmd)
                val replyBytes = fullReply.toByteArray(StandardCharsets.US_ASCII)
                val mid = replyBytes.size / 2
                if (mid > 0) {
                    _incomingChunks.emit(replyBytes.copyOfRange(0, mid))
                    kotlinx.coroutines.yield()
                    _incomingChunks.emit(replyBytes.copyOfRange(mid, replyBytes.size))
                } else {
                    _incomingChunks.emit(replyBytes)
                }
            } finally {
                inFlightCommands.decrementAndGet()
            }
        }
    }

    private fun buildStandardEcuReply(cmd: String): String {
        return when {
            cmd == "ATZ" -> "$adapterIdentity\r\r>"
            cmd == "ATE0" || cmd == "ATL0" || cmd == "ATH1" || cmd == "ATS1" -> "OK\r>"
            cmd.startsWith("ATAT") || cmd.startsWith("ATST") || cmd.startsWith("ATSP") -> "OK\r>"
            cmd == "ATI" -> "$adapterIdentity\r>"
            cmd == "STI" -> if (stiIdentity != null) "$stiIdentity\r>" else "?\r>"
            cmd == "VTI" -> if (vtiIdentity != null) "$vtiIdentity\r>" else "?\r>"
            cmd == "ATRV" -> "$pin16VoltageText\r>"
            cmd == "ATS0" || cmd == "ATAL" -> if (rejectAts0AndAtal) "?\r>" else "OK\r>"
            cmd == "0100" ->
                "SEARCHING...\r7E8 06 41 00 BE 3F A8 13\r7E9 06 41 00 98 18 00 01\r>"
            cmd == "0120" -> "7E8 06 41 20 80 02 80 01\r>"
            cmd == "0140" -> "7E8 06 41 40 40 0C 00 00\r>"
            cmd == "0902" ->
                "7E8 10 14 49 02 01 33 4E 31\r" +
                    "7E8 21 41 42 37 41 50 38 4B\r" +
                    "7E8 22 59 32 35 30 33 31 32\r>"
            cmd == "0904" ->
                "7E8 10 0B 49 04 01 4D 52 32\r" +
                    "7E8 21 30 44 45 30 31 00 00\r>"
            cmd == "0101" -> {
                if (clearedState) {
                    val countByte = if (hardFaultRelatchesAfterClear) "81" else "00"
                    "7E8 06 41 01 $countByte 07 65 65\r>"
                } else if (isCompressionDiesel) {
                    "7E8 06 41 01 82 0F EB 42\r>"
                } else {
                    "7E8 06 41 01 82 07 65 04\r>"
                }
            }
            cmd == "0103" -> "7E8 04 41 03 02 00\r>"
            cmd == "0104" -> "7E8 03 41 04 66\r>"
            cmd == "0105" -> "7E8 03 41 05 82\r>"
            cmd == "0106" -> "7E8 03 41 06 8A\r>"
            cmd == "0107" -> "7E8 03 41 07 94\r>"
            cmd == "0108" -> "7E8 03 41 08 80\r>"
            cmd == "0109" -> "7E8 03 41 09 82\r>"
            cmd == "010B" -> "7E8 03 41 0B 62\r>"
            cmd == "010C" -> {
                val rawVal = liveEngineRpm * 4
                val hi = ((rawVal ushr 8) and 0xFF).toString(16).uppercase().padStart(2, '0')
                val lo = (rawVal and 0xFF).toString(16).uppercase().padStart(2, '0')
                "7E8 04 41 0C $hi $lo\r>"
            }
            cmd == "010D" -> "7E8 03 41 0D 50\r>"
            cmd == "010F" -> "7E8 03 41 0F 46\r>"
            cmd == "0110" -> "7E8 04 41 10 0B B8\r>"
            cmd == "0111" -> "7E8 03 41 11 40\r>"
            cmd == "0131" -> if (clearedState) "7E8 04 41 31 00 00\r>" else "7E8 04 41 31 00 28\r>"
            cmd == "0142" -> "7E8 04 41 42 36 B0\r>"
            cmd == "014D" -> "7E8 04 41 4D 00 1E\r>"
            cmd == "014E" -> if (clearedState) "7E8 04 41 4E 00 00\r>" else "7E8 04 41 4E 00 3C\r>"
            cmd == "020200" -> if (clearedState) "NO DATA\r>" else "7E8 05 42 02 00 01 71\r>"
            cmd == "020500" -> "7E8 04 42 05 00 84\r>"
            cmd == "020C00" -> "7E8 05 42 0C 00 25 80\r>"
            cmd == "020D00" -> "7E8 04 42 0D 00 55\r>"
            cmd == "03" -> {
                if (!clearedState) {
                    "7E8 06 43 02 01 71 03 02\r7E9 04 43 01 07 00\r>"
                } else if (hardFaultRelatchesAfterClear) {
                    "7E8 04 43 01 01 18\r>"
                } else {
                    "7E8 02 43 00\r>"
                }
            }
            cmd == "07" -> {
                if (!clearedState) {
                    "7E8 04 47 01 04 20\r>"
                } else {
                    "7E8 02 47 00\r>"
                }
            }
            cmd == "0A" -> "7E8 04 4A 01 03 02\r>"
            cmd == "1902AF" -> {
                if (!clearedState) {
                    "7E8 07 59 02 AF 03 02 13 89\r>"
                } else {
                    "NO DATA\r>"
                }
            }
            cmd == "0621" ->
                "7E8 10 0A 46 21 80 0B 01 F4\r7E8 21 00 64 03 E8 00 00 00\r>"
            cmd == "06A2" ->
                "7E8 10 0A 46 A2 0C 24 00 07\r7E8 21 00 00 00 32 00 00 00\r>"
            cmd.startsWith("06") -> "NO DATA\r>"
            cmd == "04" -> {
                clearedState = true
                "7E8 01 44\r7E9 01 44\r>"
            }
            cmd == "14FFFFFF" -> {
                clearedState = true
                "7E8 01 54\r>"
            }
            else -> "NO DATA\r>"
        }
    }

    override suspend fun close() {
        connected.set(false)
    }
}
