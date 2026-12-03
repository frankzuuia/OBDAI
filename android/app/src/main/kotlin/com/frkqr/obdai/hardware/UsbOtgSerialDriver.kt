package com.frkqr.obdai.hardware

import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.frkqr.obdai.engine.transport.ObdByteTransport
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.io.IOException

class UsbOtgSerialDriver(
    private val usbManager: UsbManager,
    private val preferredDeviceName: String? = null,
    private val baudRate: Int = 115_200
) : ObdByteTransport {

    override val transportKind: ScannerTransportKind = ScannerTransportKind.USB_OTG

    @Volatile
    private var activeDeviceId: String = preferredDeviceName ?: "USB-OTG-AUTO"

    override val hardwareAddress: String
        get() = activeDeviceId

    @Volatile
    private var activePort: UsbSerialPort? = null
    private var ioManager: SerialInputOutputManager? = null

    private val _incomingChunks = MutableSharedFlow<ByteArray>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.SUSPEND
    )
    override val incomingChunks: Flow<ByteArray> = _incomingChunks.asSharedFlow()

    override val isConnected: Boolean
        get() = activePort?.isOpen == true

    override suspend fun connect() = withContext(Dispatchers.IO) {
        val availableDrivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        if (availableDrivers.isEmpty()) {
            throw IOException("No compatible USB-OTG serial OBD-II cable detected (FTDI/CH340/CP210x/PL2303/CDC).")
        }

        val chosenDriver = if (preferredDeviceName != null) {
            availableDrivers.firstOrNull { it.device.deviceName == preferredDeviceName }
                ?: throw IOException("Requested USB-OTG device $preferredDeviceName not found.")
        } else {
            availableDrivers.first()
        }

        if (!usbManager.hasPermission(chosenDriver.device)) {
            throw IOException("USB host permission has not been granted for ${chosenDriver.device.deviceName}.")
        }

        val connection = usbManager.openDevice(chosenDriver.device)
            ?: throw IOException("Failed opening USB host connection to ${chosenDriver.device.deviceName}.")

        val port = chosenDriver.ports.firstOrNull()
            ?: throw IOException("USB serial adapter ${chosenDriver.device.deviceName} exposed 0 serial ports.")

        port.open(connection)
        port.setParameters(
            baudRate,
            8,
            UsbSerialPort.STOPBITS_1,
            UsbSerialPort.PARITY_NONE
        )
        runCatching {
            port.dtr = true
            port.rts = true
        }

        activeDeviceId = chosenDriver.device.deviceName
        activePort = port

        val manager = SerialInputOutputManager(
            port,
            object : SerialInputOutputManager.Listener {
                override fun onNewData(data: ByteArray?) {
                    if (data != null && data.isNotEmpty()) {
                        _incomingChunks.tryEmit(data.copyOf())
                    }
                }

                override fun onRunError(e: Exception?) {
                    // Disconnected cable handled gracefully
                }
            }
        )
        ioManager = manager
        manager.start()
    }

    override suspend fun write(bytes: ByteArray) = withContext(Dispatchers.IO) {
        val port = activePort ?: throw IOException("USB-OTG serial port is not open.")
        port.write(bytes, 2_000)
    }

    override suspend fun close() = withContext(Dispatchers.IO) {
        ioManager?.listener = null
        ioManager?.stop()
        ioManager = null
        runCatching { activePort?.close() }
        activePort = null
    }
}
