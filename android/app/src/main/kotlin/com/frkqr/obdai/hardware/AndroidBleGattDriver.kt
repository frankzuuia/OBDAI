package com.frkqr.obdai.hardware

import com.frkqr.obdai.engine.fingerprint.ScannerProfiler
import com.frkqr.obdai.engine.model.GattCharacteristicDescriptor
import com.frkqr.obdai.engine.model.GattServiceDescriptor
import com.frkqr.obdai.engine.model.ResolvedBleUartPipe
import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.frkqr.obdai.engine.transport.ObdByteTransport
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.UUID

class AndroidBleGattDriver(
    private val context: Context,
    private val bluetoothAdapter: BluetoothAdapter?,
    private val macAddress: String
) : ObdByteTransport {

    companion object {
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val REQUESTED_MTU = 517
        private const val DEFAULT_BLE_PAYLOAD_BYTES = 20
    }

    override val transportKind: ScannerTransportKind = ScannerTransportKind.BLE_GATT
    override val hardwareAddress: String = macAddress

    @Volatile
    private var bluetoothGatt: BluetoothGatt? = null

    @Volatile
    private var txCharacteristic: BluetoothGattCharacteristic? = null

    @Volatile
    private var resolvedPipe: ResolvedBleUartPipe? = null

    @Volatile
    private var connectedState: Boolean = false

    @Volatile
    private var maxChunkPayloadBytes: Int = DEFAULT_BLE_PAYLOAD_BYTES

    private val writeMutex = Mutex()
    private var readyDeferred: CompletableDeferred<ResolvedBleUartPipe>? = null
    private var writeAckDeferred: CompletableDeferred<Int>? = null

    private val _incomingChunks = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.SUSPEND
    )
    override val incomingChunks: Flow<ByteArray> = _incomingChunks.asSharedFlow()

    override val isConnected: Boolean
        get() = connectedState && bluetoothGatt != null && txCharacteristic != null

    val activeResolvedPipe: ResolvedBleUartPipe?
        get() = resolvedPipe

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connectedState = true
                if (!gatt.requestMtu(REQUESTED_MTU)) {
                    gatt.discoverServices()
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connectedState = false
                readyDeferred?.completeExceptionally(
                    IOException("BLE GATT disconnected (status=$status) for $macAddress")
                )
                writeAckDeferred?.completeExceptionally(
                    IOException("BLE GATT disconnected during write (status=$status)")
                )
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && mtu > 23) {
                maxChunkPayloadBytes = (mtu - 3).coerceAtLeast(DEFAULT_BLE_PAYLOAD_BYTES)
            }
            gatt.discoverServices()
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                readyDeferred?.completeExceptionally(
                    IOException("BLE service discovery failed with status=$status")
                )
                return
            }

            val descriptors = gatt.services.map { svc ->
                GattServiceDescriptor(
                    serviceUuid = svc.uuid.toString(),
                    characteristics = svc.characteristics.map { ch ->
                        val props = ch.properties
                        GattCharacteristicDescriptor(
                            uuid = ch.uuid.toString(),
                            canWrite = (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0,
                            canWriteWithoutResponse =
                                (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0,
                            canNotify = (props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0,
                            canIndicate = (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                        )
                    }
                )
            }

            val pipe = ScannerProfiler.resolveUniversalBleObdPipe(descriptors)
            if (pipe == null) {
                readyDeferred?.completeExceptionally(
                    IOException("No compatible BLE OBD UART service/characteristic pair found on $macAddress")
                )
                return
            }

            val targetSvc = gatt.getService(UUID.fromString(pipe.serviceUuid))
            val rxChar = targetSvc?.getCharacteristic(UUID.fromString(pipe.rxNotifyUuid))
            val txChar = targetSvc?.getCharacteristic(UUID.fromString(pipe.txWriteUuid))
            if (rxChar == null || txChar == null) {
                readyDeferred?.completeExceptionally(
                    IOException("Resolved BLE characteristics vanished on $macAddress")
                )
                return
            }

            resolvedPipe = pipe
            txCharacteristic = txChar
            gatt.setCharacteristicNotification(rxChar, true)

            val cccd = rxChar.getDescriptor(CCCD_UUID)
            if (cccd != null) {
                val enableValue = if ((rxChar.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                }
                writeCccdDescriptor(gatt, cccd, enableValue)
            } else {
                readyDeferred?.complete(pipe)
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (descriptor.uuid == CCCD_UUID) {
                val pipe = resolvedPipe
                if (status == BluetoothGatt.GATT_SUCCESS && pipe != null) {
                    readyDeferred?.complete(pipe)
                } else {
                    readyDeferred?.completeExceptionally(
                        IOException("Failed enabling CCCD 0x2902 notifications (status=$status)")
                    )
                }
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (value.isNotEmpty()) {
                _incomingChunks.tryEmit(value.copyOf())
            }
        }

        @Deprecated("Required for Android API 26..32 compatibility")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                val bytes = characteristic.value
                if (bytes != null && bytes.isNotEmpty()) {
                    _incomingChunks.tryEmit(bytes.copyOf())
                }
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            writeAckDeferred?.complete(status)
        }
    }

    @SuppressLint("MissingPermission")
    private fun writeCccdDescriptor(
        gatt: BluetoothGatt,
        cccd: BluetoothGattDescriptor,
        enableValue: ByteArray
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val code = gatt.writeDescriptor(cccd, enableValue)
            if (code != BluetoothStatusCodes.SUCCESS) {
                readyDeferred?.completeExceptionally(
                    IOException("writeDescriptor(CCCD) failed immediately with code=$code")
                )
            }
        } else {
            @Suppress("DEPRECATION")
            cccd.value = enableValue
            @Suppress("DEPRECATION")
            if (!gatt.writeDescriptor(cccd)) {
                readyDeferred?.completeExceptionally(
                    IOException("Legacy writeDescriptor(CCCD) returned false")
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect() = withContext(Dispatchers.IO) {
        val adapter = bluetoothAdapter
            ?: throw IOException("BluetoothAdapter unavailable on this device.")
        if (!adapter.isEnabled) {
            throw IOException("Bluetooth is disabled.")
        }

        val deferred = CompletableDeferred<ResolvedBleUartPipe>()
        readyDeferred = deferred
        val remote = adapter.getRemoteDevice(macAddress.uppercase())
        bluetoothGatt = remote.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)

        withTimeout(12_000L) {
            deferred.await()
        }
        Unit
    }

    @SuppressLint("MissingPermission")
    override suspend fun write(bytes: ByteArray) = writeMutex.withLock {
        val gatt = bluetoothGatt ?: throw IOException("BLE GATT is not connected.")
        val txChar = txCharacteristic ?: throw IOException("BLE TX characteristic not resolved.")
        val pipe = resolvedPipe ?: throw IOException("BLE UART pipe not initialized.")

        val writeType = if (pipe.preferWriteWithoutResponse) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }

        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + maxChunkPayloadBytes, bytes.size)
            val slice = bytes.copyOfRange(offset, end)
            val ack = CompletableDeferred<Int>()
            writeAckDeferred = ack

            withContext(Dispatchers.IO) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val dispatchResult = gatt.writeCharacteristic(txChar, slice, writeType)
                    if (dispatchResult != BluetoothStatusCodes.SUCCESS) {
                        throw IOException("BLE writeCharacteristic failed with status=$dispatchResult")
                    }
                } else {
                    @Suppress("DEPRECATION")
                    txChar.writeType = writeType
                    @Suppress("DEPRECATION")
                    txChar.value = slice
                    @Suppress("DEPRECATION")
                    if (!gatt.writeCharacteristic(txChar)) {
                        throw IOException("Legacy BLE writeCharacteristic returned false")
                    }
                }
            }

            val callbackStatus = withTimeout(3_000L) { ack.await() }
            if (callbackStatus != BluetoothGatt.GATT_SUCCESS) {
                throw IOException("BLE characteristic write callback failed with status=$callbackStatus")
            }
            offset = end
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun close() = withContext(Dispatchers.IO) {
        connectedState = false
        txCharacteristic = null
        resolvedPipe = null
        runCatching { bluetoothGatt?.disconnect() }
        runCatching { bluetoothGatt?.close() }
        bluetoothGatt = null
    }
}
