package com.frkqr.obdai.hardware

import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.frkqr.obdai.engine.transport.ObdByteTransport
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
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
import java.util.UUID

class BluetoothClassicSppDriver(
    private val bluetoothAdapter: BluetoothAdapter?,
    private val macAddress: String
) : ObdByteTransport {

    companion object {
        val STANDARD_SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    override val transportKind: ScannerTransportKind = ScannerTransportKind.BLUETOOTH_CLASSIC_SPP
    override val hardwareAddress: String = macAddress

    @Volatile
    private var activeSocket: BluetoothSocket? = null
    private var readerJob: Job? = null
    private var ioScope: CoroutineScope? = null

    private val _incomingChunks = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.SUSPEND
    )
    override val incomingChunks: Flow<ByteArray> = _incomingChunks.asSharedFlow()

    override val isConnected: Boolean
        get() = activeSocket?.isConnected == true

    @SuppressLint("MissingPermission")
    override suspend fun connect() = withContext(Dispatchers.IO) {
        val adapter = bluetoothAdapter
            ?: throw IOException("BluetoothAdapter unavailable on this device.")
        if (!adapter.isEnabled) {
            throw IOException("Bluetooth is currently disabled.")
        }

        val remoteDevice = adapter.getRemoteDevice(macAddress.uppercase())
        runCatching { adapter.cancelDiscovery() }

        val socket = connectWithFallback(remoteDevice)
        activeSocket = socket

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        ioScope = scope
        readerJob = scope.launch {
            val buffer = ByteArray(512)
            val input = socket.inputStream
            try {
                while (isActive && socket.isConnected) {
                    val readCount = input.read(buffer)
                    if (readCount <= 0) break
                    _incomingChunks.emit(buffer.copyOfRange(0, readCount))
                }
            } catch (_: IOException) {
                // Socket closed cleanly or disconnected physically
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectWithFallback(device: BluetoothDevice): BluetoothSocket {
        val attempts = listOf<() -> BluetoothSocket>(
            { device.createRfcommSocketToServiceRecord(STANDARD_SPP_UUID) },
            { device.createInsecureRfcommSocketToServiceRecord(STANDARD_SPP_UUID) },
            {
                val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                method.invoke(device, 1) as BluetoothSocket
            }
        )

        var lastError: Exception? = null
        for (factory in attempts) {
            var candidate: BluetoothSocket? = null
            try {
                candidate = factory()
                candidate.connect()
                return candidate
            } catch (e: Exception) {
                lastError = e
                runCatching { candidate?.close() }
            }
        }
        throw IOException(
            "Unable to open RFCOMM SPP channel to scanner $macAddress: ${lastError?.message}",
            lastError
        )
    }

    override suspend fun write(bytes: ByteArray) = withContext(Dispatchers.IO) {
        val socket = activeSocket ?: throw IOException("Bluetooth SPP socket is not connected.")
        socket.outputStream.write(bytes)
        socket.outputStream.flush()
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
