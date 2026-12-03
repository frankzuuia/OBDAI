package com.frkqr.obdai.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(
    tableName = "local_wizard_sessions",
    indices = [
        Index(value = ["tenant_id", "vehicle_id"]),
        Index(value = ["tenant_id", "dtc_code"])
    ]
)
data class LocalWizardSessionEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "vehicle_id")
    val vehicleId: String?,
    @ColumnInfo(name = "dtc_code")
    val dtcCode: String,
    @ColumnInfo(name = "current_phase")
    val currentPhase: String,
    @ColumnInfo(name = "current_step_order")
    val currentStepOrder: Int,
    @ColumnInfo(name = "confirmed_root_cause")
    val confirmedRootCause: String?,
    @ColumnInfo(name = "safety_precautions_json")
    val safetyPrecautionsJson: String,
    @ColumnInfo(name = "required_tools_json")
    val requiredToolsJson: String,
    @ColumnInfo(name = "steps_json")
    val stepsJson: String,
    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
)

@Dao
interface LocalWizardSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWizardSession(entity: LocalWizardSessionEntity)

    @Query(
        """
        SELECT * FROM local_wizard_sessions
        WHERE tenant_id = :tenantId AND id = :wizardId
        LIMIT 1
        """
    )
    suspend fun findWizardForTenant(tenantId: String, wizardId: String): LocalWizardSessionEntity?

    @Query(
        """
        SELECT * FROM local_wizard_sessions
        WHERE tenant_id = :tenantId
        ORDER BY updated_at_epoch_ms DESC
        """
    )
    suspend fun listWizardsForTenant(tenantId: String): List<LocalWizardSessionEntity>
}
