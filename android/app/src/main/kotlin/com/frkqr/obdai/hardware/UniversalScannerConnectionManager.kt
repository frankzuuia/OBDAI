package com.frkqr.obdai.hardware

import com.frkqr.obdai.engine.clear.SafeDtcClearCoordinator
import com.frkqr.obdai.engine.fingerprint.ScannerHandshakeOrchestrator
import com.frkqr.obdai.engine.model.ScannerExecutionProfile
import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.frkqr.obdai.engine.scanner.FullVehicleScanOrchestrator
import com.frkqr.obdai.engine.transport.ObdByteTransport
import com.frkqr.obdai.engine.transport.ObdCommandSession
import android.bluetooth.BluetoothManager
import android.content.Context
import android.hardware.usb.UsbManager
import android.net.Network

sealed interface ScannerConnectionTarget {
    data class BluetoothClassic(val macAddress: String) : ScannerConnectionTarget
    data class BleUniversal(val macAddress: String) : ScannerConnectionTarget
    data class WifiTcp(
        val endpoint: WifiObdEndpoint = WifiObdEndpoint("192.168.0.10", 35000),
        val boundWifiNetwork: Network? = null
    ) : ScannerConnectionTarget

    data class UsbOtg(
        val deviceName: String? = null,
        val baudRate: Int = 115_200
    ) : ScannerConnectionTarget
}

data class ConnectedScannerRuntime(
    val transport: ObdByteTransport,
    val session: ObdCommandSession,
    val executionProfile: ScannerExecutionProfile,
    val scanOrchestrator: FullVehicleScanOrchestrator,
    val safeClearCoordinator: SafeDtcClearCoordinator
)

class UniversalScannerConnectionManager(
    private val appContext: Context
) {
    private var currentRuntime: ConnectedScannerRuntime? = null

    val activeRuntime: ConnectedScannerRuntime?
        get() = currentRuntime

    fun createTransport(target: ScannerConnectionTarget): ObdByteTransport {
        val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btAdapter = btManager?.adapter

        return when (target) {
            is ScannerConnectionTarget.BluetoothClassic ->
                BluetoothClassicSppDriver(btAdapter, target.macAddress)

            is ScannerConnectionTarget.BleUniversal ->
                AndroidBleGattDriver(appContext, btAdapter, target.macAddress)

            is ScannerConnectionTarget.WifiTcp ->
                WifiTcpObdDriver(
                    preferredEndpoint = target.endpoint,
                    boundWifiNetwork = target.boundWifiNetwork
                )

            is ScannerConnectionTarget.UsbOtg -> {
                val usbManager = appContext.getSystemService(Context.USB_SERVICE) as UsbManager
                UsbOtgSerialDriver(
                    usbManager = usbManager,
                    preferredDeviceName = target.deviceName,
                    baudRate = target.baudRate
                )
            }
        }
    }

    suspend fun connectAndHandshake(
        target: ScannerConnectionTarget,
        preferredProtocolCode: String = "0"
    ): ConnectedScannerRuntime {
        disconnect()
        val transport = createTransport(target)
        try {
            transport.connect()
            val session = ObdCommandSession(transport = transport)
            val handshake = ScannerHandshakeOrchestrator(session)
            val profile = handshake.initializeAndFingerprint(preferredProtocolCode)
            val scanner = FullVehicleScanOrchestrator(session)
            val clearCoordinator = SafeDtcClearCoordinator(session, scanner)
            val runtime = ConnectedScannerRuntime(
                transport = transport,
                session = session,
                executionProfile = profile,
                scanOrchestrator = scanner,
                safeClearCoordinator = clearCoordinator
            )
            currentRuntime = runtime
            return runtime
        } catch (t: Throwable) {
            runCatching { transport.close() }
            throw t
        }
    }

    suspend fun disconnect() {
        currentRuntime?.let { rt ->
            runCatching { rt.transport.close() }
        }
        currentRuntime = null
    }

    fun supportedTransportKinds(): List<ScannerTransportKind> = ScannerTransportKind.entries
}
