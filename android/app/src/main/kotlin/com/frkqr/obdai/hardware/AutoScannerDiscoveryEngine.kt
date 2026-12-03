package com.frkqr.obdai.hardware

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.hoho.android.usbserial.driver.UsbSerialProber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

data class DiscoveredObdScanner(
    val id: String,
    val displayName: String,
    val subtitleEs: String,
    val transport: ScannerTransportKind,
    val address: String,
    val rssiDbm: Int? = null,
    val confidenceScore: Int,
    val target: ScannerConnectionTarget
)

object ScannerNameHeuristics {
    private val KNOWN_OBD_NAME_TOKENS = listOf(
        "OBD", "ELM", "VGATE", "VLINKER", "OBDLINK", "VEEPEAK", "CARISTA",
        "KONNWEI", "BAFX", "IOS-VLINK", "ICAR", "SCAN", "AUTEL", "LAUNCH",
        "THINKDIAG", "FOXWELL", "CHX", "V-LINK", "MUCAR", "TOP", "BLUE DRIVER",
        "BLUEDRIVER", "TONWON", "NEXAS", "FIXD"
    )

    private val KNOWN_BLE_OBD_UUID_PREFIXES = listOf(
        "0000fff0", "0000ffe0", "000018f0", "e7810a71",
        "bef8d6c9", "6e400001", "49535343"
    )

    fun hasKnownObdName(name: String?): Boolean {
        val upper = name?.trim()?.uppercase().orEmpty()
        if (upper.isEmpty()) return false
        return KNOWN_OBD_NAME_TOKENS.any { token -> upper.contains(token) }
    }

    fun hasKnownObdBleUuid(serviceUuidStrings: List<String>): Boolean =
        serviceUuidStrings.any { uuid ->
            val lower = uuid.lowercase()
            KNOWN_BLE_OBD_UUID_PREFIXES.any { prefix -> lower.startsWith(prefix) }
        }

    fun scoreObdCandidate(
        name: String?,
        hasKnownObdBleUuid: Boolean = false,
        isUsbSerial: Boolean = false,
        isWifiObdReachable: Boolean = false
    ): Int {
        val matchesName = hasKnownObdName(name)
        return when {
            isUsbSerial -> 96
            isWifiObdReachable && matchesName -> 95
            isWifiObdReachable -> 90
            matchesName && hasKnownObdBleUuid -> 98
            hasKnownObdBleUuid -> 92
            matchesName -> 85
            !name.isNullOrBlank() -> 20
            else -> 10
        }
    }
}

class AutoScannerDiscoveryEngine(
    private val appContext: Context
) {
    private val wifiObdCandidates = listOf(
        WifiObdEndpoint("192.168.0.10", 35000),
        WifiObdEndpoint("192.168.4.1", 35000),
        WifiObdEndpoint("192.168.0.10", 23)
    )

    suspend fun discoverAllScanners(bleScanDurationMs: Long = 2_800L): List<DiscoveredObdScanner> =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val usbDeferred = async { scanUsbOtgAdapters() }
                val bondedBtDeferred = async { scanBondedBluetoothClassic() }
                val bleDeferred = async { scanBleNearby(bleScanDurationMs) }
                val wifiDeferred = async { probeWifiObdAdapters() }

                val combined = buildList {
                    addAll(usbDeferred.await())
                    addAll(wifiDeferred.await())
                    addAll(bleDeferred.await())
                    addAll(bondedBtDeferred.await())
                }

                // Deduplicate keeping highest score/best transport info
                val deduped = LinkedHashMap<String, DiscoveredObdScanner>()
                for (item in combined.sortedWith(
                    compareByDescending<DiscoveredObdScanner> { it.confidenceScore }
                        .thenByDescending { it.rssiDbm ?: Int.MIN_VALUE }
                )) {
                    val key = "${item.transport.name}:${item.address.uppercase()}"
                    if (!deduped.containsKey(key)) {
                        deduped[key] = item
                    }
                }
                deduped.values.toList()
            }
        }

    @SuppressLint("MissingPermission")
    private fun scanBondedBluetoothClassic(): List<DiscoveredObdScanner> = runCatching {
        val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter ?: return@runCatching emptyList()
        if (!adapter.isEnabled) return@runCatching emptyList()

        adapter.bondedDevices.orEmpty().map { device ->
            val rawName = runCatching { device.name }.getOrNull()
            val address = device.address
            val score = ScannerNameHeuristics.scoreObdCandidate(name = rawName)
            DiscoveredObdScanner(
                id = "bt_${address}",
                displayName = rawName?.takeIf { it.isNotBlank() } ?: "Dispositivo Bluetooth",
                subtitleEs = "Bluetooth Clásico Emparejado • $address",
                transport = ScannerTransportKind.BLUETOOTH_CLASSIC_SPP,
                address = address,
                rssiDbm = null,
                confidenceScore = score,
                target = ScannerConnectionTarget.BluetoothClassic(address)
            )
        }.filter { it.confidenceScore >= 75 }
    }.getOrDefault(emptyList())

    @SuppressLint("MissingPermission")
    private suspend fun scanBleNearby(scanDurationMs: Long): List<DiscoveredObdScanner> {
        val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        val scanner = runCatching { adapter.bluetoothLeScanner }.getOrNull() ?: return emptyList()

        val foundMap = ConcurrentHashMap<String, DiscoveredObdScanner>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                runCatching {
                    val device = result.device ?: return
                    val mac = device.address ?: return
                    val localName = result.scanRecord?.deviceName ?: runCatching { device.name }.getOrNull()
                    val svcUuids = result.scanRecord?.serviceUuids?.map { it.uuid.toString() }.orEmpty()
                    val knownUuid = ScannerNameHeuristics.hasKnownObdBleUuid(svcUuids)
                    val score = ScannerNameHeuristics.scoreObdCandidate(
                        name = localName,
                        hasKnownObdBleUuid = knownUuid
                    )
                    if (score >= 75) {
                        val candidate = DiscoveredObdScanner(
                            id = "ble_$mac",
                            displayName = localName?.takeIf { it.isNotBlank() } ?: "Escáner OBD BLE",
                            subtitleEs = "BLE 4.0+ Universal • Señal ${result.rssi} dBm",
                            transport = ScannerTransportKind.BLE_GATT,
                            address = mac,
                            rssiDbm = result.rssi,
                            confidenceScore = score,
                            target = ScannerConnectionTarget.BleUniversal(mac)
                        )
                        val prev = foundMap[mac]
                        if (prev == null || candidate.confidenceScore >= prev.confidenceScore) {
                            foundMap[mac] = candidate
                        }
                    }
                }
            }
        }

        val started = runCatching {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner.startScan(null, settings, callback)
            true
        }.getOrDefault(false)

        if (!started) return emptyList()

        try {
            delay(scanDurationMs.coerceIn(500L, 6_000L))
        } finally {
            runCatching { scanner.stopScan(callback) }
        }
        return foundMap.values.toList()
    }

    private fun scanUsbOtgAdapters(): List<DiscoveredObdScanner> = runCatching {
        val usbManager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return@runCatching emptyList()
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        drivers.map { drv ->
            val dev = drv.device
            val product = dev.productName ?: "Adaptador USB OBD-II"
            DiscoveredObdScanner(
                id = "usb_${dev.deviceName}",
                displayName = product,
                subtitleEs = "Cable USB-OTG Directo • ${dev.deviceName}",
                transport = ScannerTransportKind.USB_OTG,
                address = dev.deviceName,
                rssiDbm = null,
                confidenceScore = ScannerNameHeuristics.scoreObdCandidate(name = product, isUsbSerial = true),
                target = ScannerConnectionTarget.UsbOtg(deviceName = dev.deviceName)
            )
        }
    }.getOrDefault(emptyList())

    private fun probeWifiObdAdapters(): List<DiscoveredObdScanner> = runCatching {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching emptyList()
        val hasWifi = cm.allNetworks.any { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        if (!hasWifi) return@runCatching emptyList()

        wifiObdCandidates.mapNotNull { endpoint ->
            val reachable = runCatching {
                Socket().use { sock ->
                    sock.connect(InetSocketAddress(endpoint.host, endpoint.port), 450)
                    true
                }
            }.getOrDefault(false)
            if (!reachable) {
                null
            } else {
                DiscoveredObdScanner(
                    id = "wifi_${endpoint.host}:${endpoint.port}",
                    displayName = "Escáner Wi-Fi OBD-II",
                    subtitleEs = "Red Wi-Fi Directa • ${endpoint.host}:${endpoint.port}",
                    transport = ScannerTransportKind.WIFI_TCP,
                    address = "${endpoint.host}:${endpoint.port}",
                    rssiDbm = null,
                    confidenceScore = ScannerNameHeuristics.scoreObdCandidate(
                        name = "Wi-Fi OBD",
                        isWifiObdReachable = true
                    ),
                    target = ScannerConnectionTarget.WifiTcp(endpoint = endpoint)
                )
            }
        }
    }.getOrDefault(emptyList())
}
