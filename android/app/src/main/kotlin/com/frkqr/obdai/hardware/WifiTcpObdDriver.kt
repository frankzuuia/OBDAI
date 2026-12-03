package com.frkqr.obdai.hardware

import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.frkqr.obdai.engine.transport.ObdByteTransport
import android.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.SocketFactory

data class WifiObdEndpoint(
    val host: String,
    val port: Int
) {
    override fun toString(): String = "$host:$port"
}

class WifiTcpObdDriver(
    private val preferredEndpoint: WifiObdEndpoint = WifiObdEndpoint("192.168.0.10", 35000),
    private val fallbackEndpoints: List<WifiObdEndpoint> = DEFAULT_FALLBACK_ENDPOINTS,
    private val boundWifiNetwork: Network? = null,
    private val connectTimeoutMs: Int = 2_500
) : ObdByteTransport {

    companion object {
        val DEFAULT_FALLBACK_ENDPOINTS: List<WifiObdEndpoint> = listOf(
            WifiObdEndpoint("192.168.0.10", 35000),
            WifiObdEndpoint("192.168.4.1", 35000),
            WifiObdEndpoint("192.168.0.10", 23),
            WifiObdEndpoint("192.168.0.10", 8080)
        )
    }

    override val transportKind: ScannerTransportKind = ScannerTransportKind.WIFI_TCP

    @Volatile
    private var connectedEndpoint: WifiObdEndpoint = preferredEndpoint

    override val hardwareAddress: String
        get() = connectedEndpoint.toString()

    @Volatile
    private var activeSocket: Socket? = null
    private var readerJob: Job? = null
    private var ioScope: CoroutineScope? = null

    private val _incomingChunks = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.SUSPEND
    )
    override val incomingChunks: Flow<ByteArray> = _incomingChunks.asSharedFlow()

    override val isConnected: Boolean
        get() = activeSocket?.let { it.isConnected && !it.isClosed } == true

    override suspend fun connect() = withContext(Dispatchers.IO) {
        val candidates = LinkedHashSet<WifiObdEndpoint>().apply {
            add(preferredEndpoint)
            addAll(fallbackEndpoints)
        }

        val socketFactory: SocketFactory = boundWifiNetwork?.socketFactory ?: SocketFactory.getDefault()
        var established: Socket? = null
        var chosenEndpoint: WifiObdEndpoint? = null
        var lastError: Exception? = null

        for (endpoint in candidates) {
            var candidate: Socket? = null
            try {
                candidate = socketFactory.createSocket()
                candidate.tcpNoDelay = true
                candidate.keepAlive = true
                candidate.connect(InetSocketAddress(endpoint.host, endpoint.port), connectTimeoutMs)
                established = candidate
                chosenEndpoint = endpoint
                break
            } catch (e: Exception) {
                lastError = e
                runCatching { candidate?.close() }
            }
        }

        val socket = established ?: throw IOException(
            "Unable to connect to Wi-Fi OBD-II adapter across ${candidates.joinToString()}: ${lastError?.message}",
            lastError
        )
        connectedEndpoint = chosenEndpoint ?: preferredEndpoint
        activeSocket = socket

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        ioScope = scope
        readerJob = scope.launch {
            val buffer = ByteArray(512)
            val input = socket.getInputStream()
            try {
                while (isActive && !socket.isClosed) {
                    val readCount = input.read(buffer)
                    if (readCount <= 0) break
                    _incomingChunks.emit(buffer.copyOfRange(0, readCount))
                }
            } catch (_: IOException) {
                // Socket closed cleanly or Wi-Fi adapter powered off
            }
        }
    }

    override suspend fun write(bytes: ByteArray) = withContext(Dispatchers.IO) {
        val socket = activeSocket ?: throw IOException("Wi-Fi TCP OBD socket is not connected.")
        val output = socket.getOutputStream()
        output.write(bytes)
        output.flush()
    }

    override suspend fun close() = withContext(Dispatchers.IO) {
        readerJob?.cancel()
        readerJob = null
        ioScope?.cancel()
        ioScope = null
        runCatching { activeSocket?.close() }
        activeSocket = null
    }
}
