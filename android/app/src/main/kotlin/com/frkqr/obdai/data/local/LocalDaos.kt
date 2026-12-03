package com.frkqr.obdai.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface LocalVehicleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVehicle(vehicle: LocalVehicleEntity)

    @Query("SELECT * FROM local_vehicles WHERE tenant_id = :tenantId ORDER BY updated_at_epoch_ms DESC")
    suspend fun listVehiclesForTenant(tenantId: String): List<LocalVehicleEntity>

    @Query("SELECT * FROM local_vehicles WHERE tenant_id = :tenantId AND id = :vehicleId LIMIT 1")
    suspend fun getVehicleForTenant(tenantId: String, vehicleId: String): LocalVehicleEntity?
}

@Dao
interface LocalScanSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScanSession(session: LocalScanSessionEntity)

    @Query(
        """
        SELECT * FROM local_scan_sessions
        WHERE tenant_id = :tenantId AND vehicle_id = :vehicleId
        ORDER BY scanned_at_iso DESC
        """
    )
    suspend fun listSessionsForVehicle(tenantId: String, vehicleId: String): List<LocalScanSessionEntity>
}

@Dao
interface LocalDetectedDtcDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDetectedDtcs(items: List<LocalDetectedDtcEntity>)

    @Query(
        """
        SELECT * FROM local_detected_dtcs
        WHERE tenant_id = :tenantId AND scan_session_id = :scanSessionId
        ORDER BY category ASC, code ASC
        """
    )
    suspend fun listByScanSession(tenantId: String, scanSessionId: String): List<LocalDetectedDtcEntity>

    @Query(
        """
        SELECT * FROM local_detected_dtcs
        WHERE tenant_id = :tenantId AND scan_session_id = :scanSessionId AND category = :category
        ORDER BY code ASC
        """
    )
    suspend fun listByCategory(
        tenantId: String,
        scanSessionId: String,
        category: String
    ): List<LocalDetectedDtcEntity>
}

@Dao
interface LocalDtcClearAuditDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertImmutableAudit(audit: LocalDtcClearAuditEntity)

    @Query(
        """
        SELECT * FROM local_dtc_clear_audits
        WHERE tenant_id = :tenantId AND vehicle_id = :vehicleId
        ORDER BY cleared_at_iso DESC
        """
    )
    suspend fun listAuditsForVehicle(tenantId: String, vehicleId: String): List<LocalDtcClearAuditEntity>
}

@Dao
interface LocalTripBlackboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTripBlackbox(trip: LocalTripBlackboxEntity)

    @Query(
        """
        SELECT * FROM local_trip_blackboxes
        WHERE tenant_id = :tenantId AND vehicle_id = :vehicleId
        ORDER BY started_at_iso DESC
        """
    )
    suspend fun listTripsForVehicle(tenantId: String, vehicleId: String): List<LocalTripBlackboxEntity>
}

@Dao
interface OfflineDtcDictionaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntries(entries: List<OfflineDtcDictionaryEntity>)

    @Query("SELECT * FROM offline_dtc_dictionary WHERE code = :code LIMIT 1")
    suspend fun findByCode(code: String): OfflineDtcDictionaryEntity?

    @Query("SELECT COUNT(*) FROM offline_dtc_dictionary")
    suspend fun countEntries(): Int
}

@Dao
interface SyncOutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueueIdempotent(entry: SyncOutboxEntity): Long

    @Query(
        """
        SELECT * FROM sync_outbox
        WHERE tenant_id = :tenantId AND status IN ('PENDING', 'FAILED') AND attempt_count < :maxAttempts
        ORDER BY priority_order ASC, created_at_epoch_ms ASC, localSeq ASC
        LIMIT :limit
        """
    )
    suspend fun nextPendingBatchForTenant(
        tenantId: String,
        maxAttempts: Int = 5,
        limit: Int = 50
    ): List<SyncOutboxEntity>

    @Query(
        """
        UPDATE sync_outbox
        SET status = 'SYNCED', synced_at_epoch_ms = :syncedAtEpochMs, last_error = NULL
        WHERE localSeq = :localSeq AND tenant_id = :tenantId
        """
    )
    suspend fun markSynced(localSeq: Long, tenantId: String, syncedAtEpochMs: Long)

    @Query(
        """
        UPDATE sync_outbox
        SET status = 'FAILED', attempt_count = attempt_count + 1, last_error = :errorMessage
        WHERE localSeq = :localSeq AND tenant_id = :tenantId
        """
    )
    suspend fun markAttemptFailed(localSeq: Long, tenantId: String, errorMessage: String)
}
