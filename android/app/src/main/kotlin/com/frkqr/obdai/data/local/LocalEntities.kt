package com.frkqr.obdai.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "local_vehicles",
    indices = [
        Index(value = ["tenant_id"]),
        Index(value = ["tenant_id", "vin"], unique = true)
    ]
)
data class LocalVehicleEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    val vin: String?,
    val make: String,
    val model: String,
    @ColumnInfo(name = "model_year")
    val modelYear: Int,
    @ColumnInfo(name = "displacement_liters")
    val displacementLiters: Double?,
    @ColumnInfo(name = "ignition_type")
    val ignitionType: String,
    @ColumnInfo(name = "unit_alias")
    val unitAlias: String = "",
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "local_scan_sessions",
    indices = [
        Index(value = ["tenant_id"]),
        Index(value = ["tenant_id", "vehicle_id", "scanned_at_iso"])
    ]
)
data class LocalScanSessionEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "vehicle_id")
    val vehicleId: String,
    @ColumnInfo(name = "operating_regime")
    val operatingRegime: String,
    @ColumnInfo(name = "mil_check_engine_on")
    val milCheckEngineOn: Boolean,
    @ColumnInfo(name = "dtc_count_ecu_reported")
    val dtcCountEcuReported: Int,
    @ColumnInfo(name = "pid_31_km_since_clear")
    val pid31KmSinceClear: Int?,
    @ColumnInfo(name = "pin16_battery_voltage")
    val pin16BatteryVoltage: Double?,
    @ColumnInfo(name = "ecu_module_voltage_pid42")
    val ecuModuleVoltagePid42: Double?,
    @ColumnInfo(name = "readiness_monitors_json")
    val readinessMonitorsJson: String,
    @ColumnInfo(name = "live_snapshot_json")
    val liveSnapshotJson: String,
    @ColumnInfo(name = "derived_physics_json")
    val derivedPhysicsJson: String,
    @ColumnInfo(name = "raw_ecu_headers_csv")
    val rawEcuHeadersCsv: String,
    @ColumnInfo(name = "scanned_at_iso")
    val scannedAtIso: String
)

@Entity(
    tableName = "local_detected_dtcs",
    indices = [
        Index(value = ["tenant_id", "scan_session_id"]),
        Index(value = ["tenant_id", "vehicle_id", "category"])
    ]
)
data class LocalDetectedDtcEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "scan_session_id")
    val scanSessionId: String,
    @ColumnInfo(name = "vehicle_id")
    val vehicleId: String,
    @ColumnInfo(name = "ecu_address")
    val ecuAddress: String,
    @ColumnInfo(name = "ecu_module_name")
    val ecuModuleName: String,
    val code: String,
    @ColumnInfo(name = "raw_hex")
    val rawHex: String?,
    val category: String,
    @ColumnInfo(name = "system_domain")
    val systemDomain: String,
    val urgency: String,
    @ColumnInfo(name = "mode_02_freeze_frame_json")
    val mode02FreezeFrameJson: String,
    @ColumnInfo(name = "mode_06_test_result_json")
    val mode06TestResultJson: String?,
    @ColumnInfo(name = "offline_spanish_title")
    val offlineSpanishTitle: String,
    @ColumnInfo(name = "offline_spanish_explanation")
    val offlineSpanishExplanation: String,
    @ColumnInfo(name = "created_at_iso")
    val createdAtIso: String
)

@Entity(
    tableName = "local_dtc_clear_audits",
    indices = [
        Index(value = ["tenant_id", "vehicle_id", "cleared_at_iso"])
    ]
)
data class LocalDtcClearAuditEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "vehicle_id")
    val vehicleId: String,
    @ColumnInfo(name = "pre_clear_scan_session_id")
    val preClearScanSessionId: String?,
    @ColumnInfo(name = "post_clear_scan_session_id")
    val postClearScanSessionId: String?,
    @ColumnInfo(name = "authorized_by_user_id")
    val authorizedByUserId: String,
    @ColumnInfo(name = "clear_protocol_command")
    val clearProtocolCommand: String,
    @ColumnInfo(name = "engine_rpm_at_clear")
    val engineRpmAtClear: Double,
    @ColumnInfo(name = "ignition_koeo_verified")
    val ignitionKoeoVerified: Boolean,
    @ColumnInfo(name = "user_acknowledged_readiness_reset")
    val userAcknowledgedReadinessReset: Boolean,
    @ColumnInfo(name = "pre_clear_snapshot_json")
    val preClearSnapshotJson: String,
    @ColumnInfo(name = "ecu_positive_response_raw")
    val ecuPositiveResponseRaw: String?,
    @ColumnInfo(name = "permanent_dtcs_remaining_json")
    val permanentDtcsRemainingJson: String,
    @ColumnInfo(name = "relatched_dtcs_immediately_json")
    val relatchedDtcsImmediatelyJson: String,
    @ColumnInfo(name = "cleared_at_iso")
    val clearedAtIso: String
)

@Entity(
    tableName = "local_trip_blackboxes",
    indices = [
        Index(value = ["tenant_id", "vehicle_id", "started_at_iso"])
    ]
)
data class LocalTripBlackboxEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "vehicle_id")
    val vehicleId: String,
    @ColumnInfo(name = "driver_id")
    val driverId: String?,
    @ColumnInfo(name = "started_at_iso")
    val startedAtIso: String,
    @ColumnInfo(name = "ended_at_iso")
    val endedAtIso: String?,
    @ColumnInfo(name = "duration_seconds")
    val durationSeconds: Int,
    @ColumnInfo(name = "distance_km")
    val distanceKm: Double,
    @ColumnInfo(name = "stats_summary_json")
    val statsSummaryJson: String
)

@Entity(tableName = "offline_dtc_dictionary")
data class OfflineDtcDictionaryEntity(
    @PrimaryKey
    val code: String,
    @ColumnInfo(name = "system_domain")
    val systemDomain: String,
    @ColumnInfo(name = "default_urgency")
    val defaultUrgency: String,
    @ColumnInfo(name = "title_es")
    val titleEs: String,
    @ColumnInfo(name = "plain_explanation_es")
    val plainExplanationEs: String,
    @ColumnInfo(name = "common_causes_es")
    val commonCausesEs: String,
    @ColumnInfo(name = "can_drive_advice_es")
    val canDriveAdviceEs: String
)

@Entity(
    tableName = "sync_outbox",
    indices = [
        Index(value = ["idempotency_key"], unique = true),
        Index(value = ["tenant_id", "status", "priority_order", "created_at_epoch_ms"])
    ]
)
data class SyncOutboxEntity(
    @PrimaryKey(autoGenerate = true)
    val localSeq: Long = 0L,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "target_table")
    val targetTable: String,
    @ColumnInfo(name = "priority_order")
    val priorityOrder: Int,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    val status: String = STATUS_PENDING,
    @ColumnInfo(name = "attempt_count")
    val attemptCount: Int = 0,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "synced_at_epoch_ms")
    val syncedAtEpochMs: Long? = null
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_SYNCED = "SYNCED"
        const val STATUS_FAILED = "FAILED"
    }
}
