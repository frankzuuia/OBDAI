package com.frkqr.obdai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        LocalVehicleEntity::class,
        LocalScanSessionEntity::class,
        LocalDetectedDtcEntity::class,
        LocalDtcClearAuditEntity::class,
        LocalTripBlackboxEntity::class,
        LocalWizardSessionEntity::class,
        OfflineDtcDictionaryEntity::class,
        SyncOutboxEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class ObdAiOfflineDatabase : RoomDatabase() {
    abstract fun vehicleDao(): LocalVehicleDao
    abstract fun scanSessionDao(): LocalScanSessionDao
    abstract fun detectedDtcDao(): LocalDetectedDtcDao
    abstract fun dtcClearAuditDao(): LocalDtcClearAuditDao
    abstract fun tripBlackboxDao(): LocalTripBlackboxDao
    abstract fun wizardSessionDao(): LocalWizardSessionDao
    abstract fun offlineDictionaryDao(): OfflineDtcDictionaryDao
    abstract fun syncOutboxDao(): SyncOutboxDao

    companion object {
        private const val DB_NAME = "obdai_offline_multitenant.db"

        val IMMUTABILITY_CALLBACK = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS trg_immutable_clear_audit_no_update
                    BEFORE UPDATE ON local_dtc_clear_audits
                    BEGIN
                        SELECT RAISE(ABORT, 'IMMUTABLE_AUDIT_RECORD: local_dtc_clear_audits cannot be updated');
                    END;
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS trg_immutable_clear_audit_no_delete
                    BEFORE DELETE ON local_dtc_clear_audits
                    BEGIN
                        SELECT RAISE(ABORT, 'IMMUTABLE_AUDIT_RECORD: local_dtc_clear_audits cannot be deleted');
                    END;
                    """.trimIndent()
                )
            }
        }

        fun buildPersistent(context: Context): ObdAiOfflineDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                ObdAiOfflineDatabase::class.java,
                DB_NAME
            )
                .addCallback(IMMUTABILITY_CALLBACK)
                .build()

        fun buildInMemoryForTesting(context: Context): ObdAiOfflineDatabase =
            Room.inMemoryDatabaseBuilder(
                context,
                ObdAiOfflineDatabase::class.java
            )
                .allowMainThreadQueries()
                .addCallback(IMMUTABILITY_CALLBACK)
                .build()
    }
}
