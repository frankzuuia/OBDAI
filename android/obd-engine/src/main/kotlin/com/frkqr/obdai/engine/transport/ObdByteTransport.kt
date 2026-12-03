package com.frkqr.obdai.engine.transport

import com.frkqr.obdai.engine.model.ScannerTransportKind
import kotlinx.coroutines.flow.Flow

interface ObdByteTransport {
    val transportKind: ScannerTransportKind
    val hardwareAddress: String
    val isConnected: Boolean

    val incomingChunks: Flow<ByteArray>

    suspend fun connect()
    suspend fun write(bytes: ByteArray)
    suspend fun close()
}

enum class ObdResponseStatus {
    OK,
    NO_DATA,
    CAN_ERROR,
    BUFFER_FULL,
    UNABLE_TO_CONNECT,
    STOPPED,
    SYNTAX_ERROR,
    TIMEOUT,
    OVERFLOW_GUARD_TRIGGERED
}

data class ObdCommandResponse(
    val command: String,
    val status: ObdResponseStatus,
    val lines: List<String>,
    val rawTranscript: String,
    val elapsedMillis: Long
) {
    val isPositive: Boolean
        get() = status == ObdResponseStatus.OK
}
