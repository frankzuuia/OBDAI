package com.frkqr.obdai.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ScannerTransportKind {
    @SerialName("bluetooth_classic_spp")
    BLUETOOTH_CLASSIC_SPP,

    @SerialName("ble_gatt")
    BLE_GATT,

    @SerialName("wifi_tcp")
    WIFI_TCP,

    @SerialName("usb_otg")
    USB_OTG
}

@Serializable
enum class ScannerChipsetFamily {
    @SerialName("elm327_genuine")
    ELM327_GENUINE,

    @SerialName("elm327_v15_compat")
    ELM327_V15_COMPAT,

    @SerialName("elm327_v21_clone")
    ELM327_V21_CLONE,

    @SerialName("stn1110_stn2120")
    STN1110_STN2120,

    @SerialName("mic3322_vlinker")
    MIC3322_VLINKER,

    @SerialName("unknown")
    UNKNOWN
}

@Serializable
enum class IgnitionType {
    @SerialName("spark_gasoline")
    SPARK_GASOLINE,

    @SerialName("compression_diesel")
    COMPRESSION_DIESEL,

    @SerialName("hybrid")
    HYBRID,

    @SerialName("electric")
    ELECTRIC
}

@Serializable
enum class EngineOperatingRegime {
    @SerialName("koeo_switch_on")
    KOEO_SWITCH_ON,

    @SerialName("cranking")
    CRANKING,

    @SerialName("cold_open_loop")
    COLD_OPEN_LOOP,

    @SerialName("closed_loop_idle")
    CLOSED_LOOP_IDLE,

    @SerialName("closed_loop_cruise")
    CLOSED_LOOP_CRUISE,

    @SerialName("wot_enrichment")
    WOT_ENRICHMENT,

    @SerialName("dfco_coasting")
    DFCO_COASTING
}

@Serializable
enum class DtcCategory {
    @SerialName("mode_03_active")
    MODE_03_ACTIVE,

    @SerialName("mode_07_pending")
    MODE_07_PENDING,

    @SerialName("mode_0a_permanent")
    MODE_0A_PERMANENT,

    @SerialName("mode_06_monitor")
    MODE_06_MONITOR,

    @SerialName("uds_0x19_extended")
    UDS_0X19_EXTENDED
}

@Serializable
enum class UrgencyLevel {
    @SerialName("safe_monitor")
    SAFE_MONITOR,

    @SerialName("caution_service_soon")
    CAUTION_SERVICE_SOON,

    @SerialName("high_limit_load")
    HIGH_LIMIT_LOAD,

    @SerialName("critical_stop_now")
    CRITICAL_STOP_NOW
}

@Serializable
enum class SystemDomain {
    @SerialName("powertrain")
    POWERTRAIN,

    @SerialName("chassis")
    CHASSIS,

    @SerialName("body")
    BODY,

    @SerialName("network")
    NETWORK,

    @SerialName("manufacturer_custom")
    MANUFACTURER_CUSTOM
}

@Serializable
data class GattCharacteristicDescriptor(
    val uuid: String,
    val canWrite: Boolean,
    val canWriteWithoutResponse: Boolean,
    val canNotify: Boolean,
    val canIndicate: Boolean
)

@Serializable
data class GattServiceDescriptor(
    val serviceUuid: String,
    val characteristics: List<GattCharacteristicDescriptor>
)

@Serializable
data class ResolvedBleUartPipe(
    val profileName: String,
    val serviceUuid: String,
    val rxNotifyUuid: String,
    val txWriteUuid: String,
    val preferWriteWithoutResponse: Boolean,
    val discoveryMethod: String
)

@Serializable
data class HandshakeProbeEvidence(
    val atiResponse: String,
    val stiResponse: String? = null,
    val vtiResponse: String? = null,
    val ats0Accepted: Boolean,
    val ath1Accepted: Boolean,
    val atalAccepted: Boolean,
    val pin16VoltageVolts: Double? = null
)

@Serializable
data class ScannerExecutionProfile(
    val chipsetFamily: ScannerChipsetFamily,
    val isSuspectV21Clone: Boolean,
    val useSpacesOff: Boolean,
    val useHeadersOn: Boolean,
    val useLongFrames: Boolean,
    val adaptiveTimingMode: Int,
    val optimalTimeoutHex: String,
    val firmwareIdRaw: String = "",
    val pin16VoltageVolts: Double? = null
)

@Serializable
data class ReadinessSummary(
    val milCheckEngineOn: Boolean,
    val ecuReportedDtcCount: Int,
    val ignitionType: IgnitionType,
    val supportedMonitorsCount: Int,
    val incompleteMonitors: List<String>
)

@Serializable
data class Mode02FreezeFrameSnapshot(
    val triggerDtcCode: String? = null,
    val coolantTempC: Double? = null,
    val engineRpm: Double? = null,
    val vehicleSpeedKmh: Double? = null
)

@Serializable
data class Mode06MonitorResult(
    val ecuHeader: String,
    val ecuModuleName: String,
    val obdMidHex: String,
    val monitorName: String,
    val testIdHex: String,
    val uasidHex: String,
    val unitLabel: String,
    val measuredValue: Double,
    val minLimit: Double,
    val maxLimit: Double,
    val passed: Boolean,
    val incipientAnomaly: Boolean
)

@Serializable
data class DetectedFaultRecord(
    val ecuAddress: String,
    val ecuModuleName: String,
    val code: String,
    val rawHex: String,
    val category: DtcCategory,
    val systemDomain: SystemDomain,
    val isManufacturerSpecific: Boolean,
    val urgency: UrgencyLevel,
    val failureTypeByteHex: String? = null,
    val udsStatusMask: Int? = null,
    val mode02FreezeFrame: Mode02FreezeFrameSnapshot? = null,
    val mode06TestResult: Mode06MonitorResult? = null
)

@Serializable
data class LiveTelemetrySnapshot(
    val engineRpm: Double = 0.0,
    val vehicleSpeedKmh: Double = 0.0,
    val coolantTempC: Double = 25.0,
    val intakeAirTempC: Double = 25.0,
    val mapKpa: Double = 100.0,
    val mafGramsPerSec: Double = 0.0,
    val throttlePositionPct: Double = 0.0,
    val calculatedLoadPct: Double = 0.0,
    val stftBank1Pct: Double = 0.0,
    val ltftBank1Pct: Double = 0.0,
    val stftBank2Pct: Double? = null,
    val ltftBank2Pct: Double? = null,
    val closedLoopActive: Boolean = false,
    val pin16BatteryVoltage: Double? = null,
    val ecuModuleVoltagePid42: Double? = null,
    val pid31KmSinceClear: Int? = null,
    val pid4dMinutesMilOn: Int? = null,
    val pid4eMinutesSinceClear: Int? = null
)

@Serializable
data class UsedCarAuditVector(
    val pid31KmSinceClear: Int?,
    val incompleteMonitorsCount: Int,
    val permanentDtcsCount: Int,
    val activeDtcsCount: Int,
    val milCheckEngineOn: Boolean,
    val recentClearSuspected: Boolean,
    val hiddenPermanentFaultDetected: Boolean
)

@Serializable
data class DerivedScanPhysics(
    val volumetricEfficiencyPct: Double,
    val harnessVoltageDropVolts: Double?,
    val chargingUnderLoadConfirmedFault: Boolean,
    val smartAlternatorNormalEconomyWindow: Boolean,
    val usedCarAudit: UsedCarAuditVector
)

@Serializable
data class FullVehicleScanReport(
    val vin: String?,
    val calibrationId: String?,
    val supportedPidsHex: List<String>,
    val rawEcuHeadersSeen: List<String>,
    val operatingRegime: EngineOperatingRegime,
    val readiness: ReadinessSummary,
    val liveSnapshot: LiveTelemetrySnapshot,
    val freezeFrame: Mode02FreezeFrameSnapshot?,
    val activeDtcsMode03: List<DetectedFaultRecord>,
    val pendingDtcsMode07: List<DetectedFaultRecord>,
    val permanentDtcsMode0A: List<DetectedFaultRecord>,
    val udsExtendedDtcs: List<DetectedFaultRecord>,
    val mode06Monitors: List<Mode06MonitorResult>,
    val derivedPhysics: DerivedScanPhysics
) {
    fun allDividedFaultRecords(): List<DetectedFaultRecord> {
        val monitorAnomalies = mode06Monitors
            .filter { !it.passed || it.incipientAnomaly }
            .map { m ->
                DetectedFaultRecord(
                    ecuAddress = m.ecuHeader,
                    ecuModuleName = m.ecuModuleName,
                    code = "M06-${m.obdMidHex}-${m.testIdHex}",
                    rawHex = "${m.obdMidHex}${m.testIdHex}${m.uasidHex}",
                    category = DtcCategory.MODE_06_MONITOR,
                    systemDomain = SystemDomain.POWERTRAIN,
                    isManufacturerSpecific = false,
                    urgency = if (!m.passed) UrgencyLevel.CAUTION_SERVICE_SOON else UrgencyLevel.SAFE_MONITOR,
                    mode06TestResult = m
                )
            }
        return activeDtcsMode03 + pendingDtcsMode07 + permanentDtcsMode0A + udsExtendedDtcs + monitorAnomalies
    }
}
