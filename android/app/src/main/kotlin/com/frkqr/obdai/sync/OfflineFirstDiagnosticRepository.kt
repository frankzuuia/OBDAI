package com.frkqr.obdai.sync

import com.frkqr.obdai.data.local.LocalDetectedDtcEntity
import com.frkqr.obdai.data.local.LocalDtcClearAuditEntity
import com.frkqr.obdai.data.local.LocalScanSessionEntity
import com.frkqr.obdai.data.local.LocalTripBlackboxEntity
import com.frkqr.obdai.data.local.LocalVehicleEntity
import com.frkqr.obdai.data.local.LocalWizardSessionEntity
import com.frkqr.obdai.data.local.ObdAiOfflineDatabase
import com.frkqr.obdai.data.local.SpanishOfflineDtcCatalog
import com.frkqr.obdai.data.local.SyncOutboxEntity
import com.frkqr.obdai.engine.blackbox.TripBlackboxDigest
import com.frkqr.obdai.engine.clear.DtcClearExecutionResult
import com.frkqr.obdai.engine.model.FullVehicleScanReport
import com.frkqr.obdai.engine.model.WizardStateSnapshotPayload
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

interface SupabaseRestTransport {
    suspend fun upsertTableRow(
        tableName: String,
        payloadJson: String,
        bearerAccessToken: String
    ): Result<Unit>
}

class HttpUrlSupabaseRestTransport(
    private val supabaseUrl: String,
    private val supabasePublishableKey: String
) : SupabaseRestTransport {
    override suspend fun upsertTableRow(
        tableName: String,
        payloadJson: String,
        bearerAccessToken: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = supabaseUrl.trimEnd('/')
            val endpoint = URL("$base/rest/v1/$tableName")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("apikey", supabasePublishableKey)
                setRequestProperty("Authorization", "Bearer $bearerAccessToken")
                setRequestProperty("Prefer", "resolution=merge-duplicates,return=minimal")
            }
            try {
                OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(payloadJson)
                    writer.flush()
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errText = runCatching {
                        conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.readText()
                    }.getOrNull().orEmpty()
                    throw IllegalStateException("Supabase REST $tableName returned HTTP $code: $errText")
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}

data class OutboxFlushSummary(
    val attempted: Int,
    val synced: Int,
    val failed: Int
)

class OfflineFirstDiagnosticRepository(
    private val db: ObdAiOfflineDatabase,
    private val json: Json = Json { encodeDefaults = true; explicitNulls = false },
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val clockIsoUtc: () -> String = { Instant.now().toString() }
) {
    companion object {
        const val PRIORITY_VEHICLES = 10
        const val PRIORITY_SCAN_SESSIONS = 20
        const val PRIORITY_DETECTED_DTCS = 30
        const val PRIORITY_CLEAR_AUDITS = 40
        const val PRIORITY_TRIP_BLACKBOXES = 50
    }

    suspend fun ensureOfflineSpanishDictionarySeeded() {
        if (db.offlineDictionaryDao().countEntries() == 0) {
            db.offlineDictionaryDao().upsertEntries(SpanishOfflineDtcCatalog.SEED_ENTRIES)
        }
    }

    suspend fun registerVehicleOfflineFirst(
        tenantId: String,
        vehicleId: String = UUID.randomUUID().toString(),
        vin: String?,
        make: String,
        model: String,
        modelYear: Int,
        displacementLiters: Double?,
        ignitionType: String,
        unitAlias: String = ""
    ): LocalVehicleEntity {
        require(tenantId.isNotBlank()) { "tenantId is mandatory for multi-tenant isolation." }
        val nowMs = clockEpochMs()
        val entity = LocalVehicleEntity(
            id = vehicleId,
            tenantId = tenantId,
            vin = vin?.uppercase(),
            make = make,
            model = model,
            modelYear = modelYear,
            displacementLiters = displacementLiters,
            ignitionType = ignitionType,
            unitAlias = unitAlias,
            updatedAtEpochMs = nowMs
        )

        val payload = buildJsonObject {
            put("id", JsonPrimitive(entity.id))
            put("tenant_id", JsonPrimitive(entity.tenantId))
            if (entity.vin != null) put("vin", JsonPrimitive(entity.vin))
            put("make", JsonPrimitive(entity.make))
            put("model", JsonPrimitive(entity.model))
            put("model_year", JsonPrimitive(entity.modelYear))
            if (entity.displacementLiters != null) {
                put("displacement_liters", JsonPrimitive(entity.displacementLiters))
            }
            put("ignition_type", JsonPrimitive(entity.ignitionType))
            put("unit_alias", JsonPrimitive(entity.unitAlias))
        }.toString()

        db.withTransaction {
            db.vehicleDao().upsertVehicle(entity)
            db.syncOutboxDao().enqueueIdempotent(
                SyncOutboxEntity(
                    idempotencyKey = sha256Hex("vehicles:${entity.tenantId}:${entity.id}:$nowMs"),
                    tenantId = entity.tenantId,
                    targetTable = "vehicles",
                    priorityOrder = PRIORITY_VEHICLES,
                    payloadJson = payload,
                    createdAtEpochMs = nowMs
                )
            )
        }
        return entity
    }

    suspend fun persistScanReportOfflineFirst(
        tenantId: String,
        vehicleId: String,
        report: FullVehicleScanReport,
        scanSessionId: String = UUID.randomUUID().toString()
    ): String {
        require(tenantId.isNotBlank()) { "tenantId is mandatory." }
        ensureOfflineSpanishDictionarySeeded()

        val scannedIso = clockIsoUtc()
        val nowMs = clockEpochMs()
        val readinessJson = json.encodeToString(report.readiness)
        val liveSnapshotJson = json.encodeToString(report.liveSnapshot)
        val derivedPhysicsJson = json.encodeToString(report.derivedPhysics)

        val sessionEntity = LocalScanSessionEntity(
            id = scanSessionId,
            tenantId = tenantId,
            vehicleId = vehicleId,
            operatingRegime = json.encodeToString(report.operatingRegime).trim('"'),
            milCheckEngineOn = report.readiness.milCheckEngineOn,
            dtcCountEcuReported = report.readiness.ecuReportedDtcCount,
            pid31KmSinceClear = report.liveSnapshot.pid31KmSinceClear,
            pin16BatteryVoltage = report.liveSnapshot.pin16BatteryVoltage,
            ecuModuleVoltagePid42 = report.liveSnapshot.ecuModuleVoltagePid42,
            readinessMonitorsJson = readinessJson,
            liveSnapshotJson = liveSnapshotJson,
            derivedPhysicsJson = derivedPhysicsJson,
            rawEcuHeadersCsv = report.rawEcuHeadersSeen.joinToString(","),
            scannedAtIso = scannedIso
        )

        val sessionPayload = buildJsonObject {
            put("id", JsonPrimitive(scanSessionId))
            put("tenant_id", JsonPrimitive(tenantId))
            put("vehicle_id", JsonPrimitive(vehicleId))
            put("operating_regime", JsonPrimitive(sessionEntity.operatingRegime))
            put("mil_check_engine_on", JsonPrimitive(sessionEntity.milCheckEngineOn))
            put("dtc_count_ecu_reported", JsonPrimitive(sessionEntity.dtcCountEcuReported))
            if (sessionEntity.pid31KmSinceClear != null) {
                put("pid_31_km_since_clear", JsonPrimitive(sessionEntity.pid31KmSinceClear))
            }
            if (sessionEntity.pin16BatteryVoltage != null) {
                put("pin16_battery_voltage", JsonPrimitive(sessionEntity.pin16BatteryVoltage))
            }
            if (sessionEntity.ecuModuleVoltagePid42 != null) {
                put("ecu_module_voltage_pid42", JsonPrimitive(sessionEntity.ecuModuleVoltagePid42))
            }
            put("readiness_monitors", json.parseToJsonElement(readinessJson))
            put("live_snapshot", json.parseToJsonElement(liveSnapshotJson))
            put("derived_physics", json.parseToJsonElement(derivedPhysicsJson))
            put(
                "raw_ecu_headers_seen",
                buildJsonArray { report.rawEcuHeadersSeen.forEach { add(JsonPrimitive(it)) } }
            )
            put("scanned_at", JsonPrimitive(scannedIso))
        }.toString()

        val faultRecords = report.allDividedFaultRecords()
        val dtcEntities = ArrayList<LocalDetectedDtcEntity>(faultRecords.size)
        val dtcOutboxPayloads = ArrayList<Pair<String, String>>(faultRecords.size)

        for ((idx, fault) in faultRecords.withIndex()) {
            val dtcId = UUID.nameUUIDFromBytes(
                "$tenantId:$scanSessionId:${fault.ecuAddress}:${fault.category}:${fault.code}:$idx"
                    .toByteArray(StandardCharsets.UTF_8)
            ).toString()

            val baseLookupCode = fault.code.substringBefore('-').uppercase()
            val dict = db.offlineDictionaryDao().findByCode(baseLookupCode)
                ?: SpanishOfflineDtcCatalog.fallbackForUnknownCode(
                    fault.code,
                    fault.systemDomain,
                    fault.urgency
                )

            val categoryWire = json.encodeToString(fault.category).trim('"')
            val domainWire = json.encodeToString(fault.systemDomain).trim('"')
            val urgencyWire = json.encodeToString(fault.urgency).trim('"')
            val ffJson = fault.mode02FreezeFrame?.let { json.encodeToString(it) } ?: "{}"
            val m06Json = fault.mode06TestResult?.let { json.encodeToString(it) }

            dtcEntities.add(
                LocalDetectedDtcEntity(
                    id = dtcId,
                    tenantId = tenantId,
                    scanSessionId = scanSessionId,
                    vehicleId = vehicleId,
                    ecuAddress = fault.ecuAddress,
                    ecuModuleName = fault.ecuModuleName,
                    code = fault.code,
                    rawHex = fault.rawHex,
                    category = categoryWire,
                    systemDomain = domainWire,
                    urgency = urgencyWire,
                    mode02FreezeFrameJson = ffJson,
                    mode06TestResultJson = m06Json,
                    offlineSpanishTitle = dict.titleEs,
                    offlineSpanishExplanation = dict.plainExplanationEs,
                    createdAtIso = scannedIso
                )
            )

            val dtcSupabaseJson = buildJsonObject {
                put("id", JsonPrimitive(dtcId))
                put("tenant_id", JsonPrimitive(tenantId))
                put("scan_session_id", JsonPrimitive(scanSessionId))
                put("vehicle_id", JsonPrimitive(vehicleId))
                put("ecu_address", JsonPrimitive(fault.ecuAddress))
                put("ecu_module_name", JsonPrimitive(fault.ecuModuleName))
                put("code", JsonPrimitive(fault.code))
                put("raw_hex", JsonPrimitive(fault.rawHex))
                put("category", JsonPrimitive(categoryWire))
                put("system_domain", JsonPrimitive(domainWire))
                put("urgency", JsonPrimitive(urgencyWire))
                put("mode_02_freeze_frame", json.parseToJsonElement(ffJson))
                if (m06Json != null) {
                    put("mode_06_test_result", json.parseToJsonElement(m06Json))
                } else {
                    put("mode_06_test_result", JsonNull)
                }
            }.toString()

            dtcOutboxPayloads.add(dtcId to dtcSupabaseJson)
        }

        db.withTransaction {
            db.scanSessionDao().insertScanSession(sessionEntity)
            db.syncOutboxDao().enqueueIdempotent(
                SyncOutboxEntity(
                    idempotencyKey = sha256Hex("scan_sessions:$tenantId:$scanSessionId"),
                    tenantId = tenantId,
                    targetTable = "scan_sessions",
                    priorityOrder = PRIORITY_SCAN_SESSIONS,
                    payloadJson = sessionPayload,
                    createdAtEpochMs = nowMs
                )
            )

            if (dtcEntities.isNotEmpty()) {
                db.detectedDtcDao().insertDetectedDtcs(dtcEntities)
                for ((dtcId, dtcJson) in dtcOutboxPayloads) {
                    db.syncOutboxDao().enqueueIdempotent(
                        SyncOutboxEntity(
                            idempotencyKey = sha256Hex("detected_dtcs:$tenantId:$dtcId"),
                            tenantId = tenantId,
                            targetTable = "detected_dtcs",
                            priorityOrder = PRIORITY_DETECTED_DTCS,
                            payloadJson = dtcJson,
                            createdAtEpochMs = nowMs
                        )
                    )
                }
            }
        }

        return scanSessionId
    }

    suspend fun persistAuditedClearOfflineFirst(
        tenantId: String,
        vehicleId: String,
        authorizedByUserId: String,
        preClearScanSessionId: String,
        preClearReport: FullVehicleScanReport,
        clearResult: DtcClearExecutionResult
    ): LocalDtcClearAuditEntity {
        require(clearResult.clearedSuccessfully) {
            "Cannot record positive Mode 04 clear audit when clearedSuccessfully=false."
        }
        require(clearResult.verifiedLiveRpmAtClear == 0.0) {
            "Supabase/Room invariant requires engine_rpm_at_clear == 0."
        }

        val postReport = clearResult.postClearScanReport
        val postSessionId = if (postReport != null) {
            persistScanReportOfflineFirst(
                tenantId = tenantId,
                vehicleId = vehicleId,
                report = postReport
            )
        } else {
            null
        }

        val auditId = UUID.randomUUID().toString()
        val clearedIso = clockIsoUtc()
        val nowMs = clockEpochMs()
        val preSnapshotJson = json.encodeToString(preClearReport)
        val permanentJson = json.encodeToString(clearResult.permanentDtcsRemaining)
        val relatchedJson = json.encodeToString(clearResult.relatchedDtcsImmediately)

        val auditEntity = LocalDtcClearAuditEntity(
            id = auditId,
            tenantId = tenantId,
            vehicleId = vehicleId,
            preClearScanSessionId = preClearScanSessionId,
            postClearScanSessionId = postSessionId,
            authorizedByUserId = authorizedByUserId,
            clearProtocolCommand = clearResult.clearProtocolCommand,
            engineRpmAtClear = clearResult.verifiedLiveRpmAtClear,
            ignitionKoeoVerified = true,
            userAcknowledgedReadinessReset = true,
            preClearSnapshotJson = preSnapshotJson,
            ecuPositiveResponseRaw = clearResult.ecuPositiveResponseRaw,
            permanentDtcsRemainingJson = permanentJson,
            relatchedDtcsImmediatelyJson = relatchedJson,
            clearedAtIso = clearedIso
        )

        val outboxPayload = buildJsonObject {
            put("id", JsonPrimitive(auditId))
            put("tenant_id", JsonPrimitive(tenantId))
            put("vehicle_id", JsonPrimitive(vehicleId))
            put("pre_clear_scan_session_id", JsonPrimitive(preClearScanSessionId))
            if (postSessionId != null) {
                put("post_clear_scan_session_id", JsonPrimitive(postSessionId))
            }
            put("authorized_by", JsonPrimitive(authorizedByUserId))
            put("clear_protocol_command", JsonPrimitive(clearResult.clearProtocolCommand))
            put("engine_rpm_at_clear", JsonPrimitive(0))
            put("ignition_koeo_verified", JsonPrimitive(true))
            put("user_acknowledged_readiness_reset", JsonPrimitive(true))
            put("pre_clear_snapshot", json.parseToJsonElement(preSnapshotJson))
            if (clearResult.ecuPositiveResponseRaw != null) {
                put("ecu_positive_response_raw", JsonPrimitive(clearResult.ecuPositiveResponseRaw))
            }
            put(
                "permanent_dtcs_remaining",
                buildJsonArray { clearResult.permanentDtcsRemaining.forEach { add(JsonPrimitive(it)) } }
            )
            put(
                "relatched_dtcs_immediately",
                buildJsonArray { clearResult.relatchedDtcsImmediately.forEach { add(JsonPrimitive(it)) } }
            )
            put("cleared_at", JsonPrimitive(clearedIso))
        }.toString()

        db.withTransaction {
            db.dtcClearAuditDao().insertImmutableAudit(auditEntity)
            db.syncOutboxDao().enqueueIdempotent(
                SyncOutboxEntity(
                    idempotencyKey = sha256Hex("dtc_clear_audits:$tenantId:$auditId"),
                    tenantId = tenantId,
                    targetTable = "dtc_clear_audits",
                    priorityOrder = PRIORITY_CLEAR_AUDITS,
                    payloadJson = outboxPayload,
                    createdAtEpochMs = nowMs
                )
            )
        }

        return auditEntity
    }

    suspend fun persistTripBlackboxOfflineFirst(
        tenantId: String,
        vehicleId: String,
        driverId: String?,
        startedAtIso: String,
        endedAtIso: String,
        digest: TripBlackboxDigest,
        tripId: String = UUID.randomUUID().toString()
    ): LocalTripBlackboxEntity {
        val nowMs = clockEpochMs()
        val digestJson = json.encodeToString(digest)
        val entity = LocalTripBlackboxEntity(
            id = tripId,
            tenantId = tenantId,
            vehicleId = vehicleId,
            driverId = driverId,
            startedAtIso = startedAtIso,
            endedAtIso = endedAtIso,
            durationSeconds = digest.durationSeconds,
            distanceKm = digest.distanceKm,
            statsSummaryJson = digestJson
        )

        val payload = buildJsonObject {
            put("id", JsonPrimitive(tripId))
            put("tenant_id", JsonPrimitive(tenantId))
            put("vehicle_id", JsonPrimitive(vehicleId))
            if (driverId != null) put("driver_id", JsonPrimitive(driverId))
            put("started_at", JsonPrimitive(startedAtIso))
            put("ended_at", JsonPrimitive(endedAtIso))
            put("duration_seconds", JsonPrimitive(digest.durationSeconds))
            put("distance_km", JsonPrimitive(digest.distanceKm))
            put("stats_summary", json.parseToJsonElement(digestJson))
            put("offline_synced", JsonPrimitive(true))
        }.toString()

        db.withTransaction {
            db.tripBlackboxDao().insertTripBlackbox(entity)
            db.syncOutboxDao().enqueueIdempotent(
                SyncOutboxEntity(
                    idempotencyKey = sha256Hex("trip_blackboxes:$tenantId:$tripId"),
                    tenantId = tenantId,
                    targetTable = "trip_blackboxes",
                    priorityOrder = PRIORITY_TRIP_BLACKBOXES,
                    payloadJson = payload,
                    createdAtEpochMs = nowMs
                )
            )
        }
        return entity
    }

    suspend fun persistWizardSnapshotLocal(
        tenantId: String,
        vehicleId: String?,
        wizard: WizardStateSnapshotPayload
    ): LocalWizardSessionEntity {
        require(tenantId.isNotBlank()) { "tenantId is mandatory." }
        val entity = LocalWizardSessionEntity(
            id = wizard.wizardId,
            tenantId = tenantId,
            vehicleId = vehicleId,
            dtcCode = wizard.dtcCode,
            currentPhase = wizard.currentPhase,
            currentStepOrder = wizard.currentStepOrder,
            confirmedRootCause = wizard.confirmedRootCause,
            safetyPrecautionsJson = json.encodeToString(wizard.safetyPrecautions),
            requiredToolsJson = json.encodeToString(wizard.requiredTools),
            stepsJson = json.encodeToString(wizard.steps),
            updatedAtEpochMs = clockEpochMs()
        )
        db.wizardSessionDao().upsertWizardSession(entity)
        return entity
    }

    suspend fun flushPendingOutboxForTenant(
        tenantId: String,
        bearerAccessToken: String,
        restTransport: SupabaseRestTransport
    ): OutboxFlushSummary {
        val batch = db.syncOutboxDao().nextPendingBatchForTenant(tenantId = tenantId)
        var syncedCount = 0
        var failedCount = 0

        for (item in batch) {
            val res = restTransport.upsertTableRow(
                tableName = item.targetTable,
                payloadJson = item.payloadJson,
                bearerAccessToken = bearerAccessToken
            )
            if (res.isSuccess) {
                db.syncOutboxDao().markSynced(
                    localSeq = item.localSeq,
                    tenantId = tenantId,
                    syncedAtEpochMs = clockEpochMs()
                )
                syncedCount += 1
            } else {
                val message = res.exceptionOrNull()?.message ?: "Unknown sync transport error"
                db.syncOutboxDao().markAttemptFailed(
                    localSeq = item.localSeq,
                    tenantId = tenantId,
                    errorMessage = message
                )
                failedCount += 1
                break
            }
        }

        return OutboxFlushSummary(
            attempted = syncedCount + failedCount,
            synced = syncedCount,
            failed = failedCount
        )
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(((b.toInt() and 0xFF).toString(16)).padStart(2, '0'))
        }
        return sb.toString()
    }
}
