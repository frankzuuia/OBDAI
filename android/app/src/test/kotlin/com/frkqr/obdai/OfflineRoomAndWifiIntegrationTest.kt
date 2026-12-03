package com.frkqr.obdai

import com.frkqr.obdai.data.local.ObdAiOfflineDatabase
import com.frkqr.obdai.hardware.WifiObdEndpoint
import com.frkqr.obdai.hardware.WifiTcpObdDriver
import com.frkqr.obdai.sync.OfflineFirstDiagnosticRepository
import com.frkqr.obdai.sync.SupabaseRestTransport
import com.frkqr.obdai.engine.blackbox.TripBlackboxAggregator
import com.frkqr.obdai.engine.clear.SafeDtcClearCoordinator
import com.frkqr.obdai.engine.fingerprint.ScannerHandshakeOrchestrator
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.scanner.FullVehicleScanOrchestrator
import com.frkqr.obdai.engine.transport.ObdCommandSession
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineRoomAndWifiIntegrationTest {

    private lateinit var db: ObdAiOfflineDatabase
    private lateinit var repository: OfflineFirstDiagnosticRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = ObdAiOfflineDatabase.buildInMemoryForTesting(context)
        repository = OfflineFirstDiagnosticRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `BG3-06 executes real TCP loopback Wi-Fi OBD scan+clear, enforces Room multi-tenant isolation, SQLite immutability trigger, and idempotent outbox sync`() = runBlocking {
        val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val livePort = serverSocket.localPort
        val deadPort = if (livePort > 30000) livePort - 1 else livePort + 1
        val executor = Executors.newSingleThreadExecutor()

        var ecuCleared = false
        executor.submit {
            runCatching {
                serverSocket.accept().use { client ->
                    val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII))
                    val writer = OutputStreamWriter(client.getOutputStream(), StandardCharsets.US_ASCII)
                    val lineBuf = StringBuilder()
                    while (true) {
                        val ch = reader.read()
                        if (ch < 0) break
                        if (ch == '\r'.code || ch == '\n'.code) {
                            val cmd = lineBuf.toString().trim().uppercase()
                            lineBuf.clear()
                            if (cmd.isEmpty()) continue
                            val reply = when {
                                cmd == "ATZ" -> "ELM327 v1.5\r>"
                                cmd.startsWith("AT") && cmd != "ATRV" && cmd != "ATI" -> "OK\r>"
                                cmd == "ATI" -> "ELM327 v1.5\r>"
                                cmd == "STI" || cmd == "VTI" -> "?\r>"
                                cmd == "ATRV" -> "12.70V\r>"
                                cmd == "0100" -> "7E8 06 41 00 BE 3F A8 13\r>"
                                cmd == "0902" ->
                                    "7E8 10 14 49 02 01 33 4E 31\r" +
                                        "7E8 21 41 42 37 41 50 38 4B\r" +
                                        "7E8 22 59 32 35 30 33 31 32\r>"
                                cmd == "0101" -> if (ecuCleared) "7E8 06 41 01 00 07 65 65\r>" else "7E8 06 41 01 82 07 65 04\r>"
                                cmd == "010C" -> "7E8 04 41 0C 00 00\r>"
                                cmd == "03" -> if (ecuCleared) "7E8 02 43 00\r>" else "7E8 06 43 02 01 71 99 99\r>"
                                cmd == "0A" -> "7E8 04 4A 01 03 02\r>"
                                cmd == "04" -> {
                                    ecuCleared = true
                                    "7E8 01 44\r>"
                                }
                                else -> "NO DATA\r>"
                            }
                            writer.write(reply)
                            writer.flush()
                        } else {
                            lineBuf.append(ch.toChar())
                        }
                    }
                }
            }
        }

        val wifiDriver = WifiTcpObdDriver(
            preferredEndpoint = WifiObdEndpoint("127.0.0.1", deadPort),
            fallbackEndpoints = listOf(WifiObdEndpoint("127.0.0.1", livePort)),
            connectTimeoutMs = 400
        )

        try {
            wifiDriver.connect()
            assertTrue(wifiDriver.isConnected)
            assertEquals("127.0.0.1:$livePort", wifiDriver.hardwareAddress)

            val session = ObdCommandSession(wifiDriver)
            ScannerHandshakeOrchestrator(session).initializeAndFingerprint()
            val scanOrchestrator = FullVehicleScanOrchestrator(session)
            val clearCoordinator = SafeDtcClearCoordinator(session, scanOrchestrator)

            val preReport = scanOrchestrator.runFullDiagnosticSweep()
            assertEquals("3N1AB7AP8KY250312", preReport.vin)
            assertEquals(2, preReport.activeDtcsMode03.size)

            val tenantAlfa = "11111111-1111-4111-8111-111111111111"
            val tenantBeta = "22222222-2222-4222-8222-222222222222"
            val userAlfa = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"

            val vehicleAlfa = repository.registerVehicleOfflineFirst(
                tenantId = tenantAlfa,
                vin = preReport.vin,
                make = "Nissan",
                model = "Sentra",
                modelYear = 2019,
                displacementLiters = 1.8,
                ignitionType = "spark_gasoline"
            )

            val preScanId = repository.persistScanReportOfflineFirst(
                tenantId = tenantAlfa,
                vehicleId = vehicleAlfa.id,
                report = preReport
            )

            // Verify Spanish offline dictionary hydrated both known (P0171) and unknown (B1999) codes offline
            val storedDtcsAlfa = db.detectedDtcDao().listByScanSession(tenantAlfa, preScanId)
            assertEquals(3, storedDtcsAlfa.size)
            val storedP0171 = storedDtcsAlfa.first { it.code == "P0171" }
            assertTrue(storedP0171.offlineSpanishTitle.contains("Mezcla demasiado pobre"))

            // Cross-tenant isolation: Tenant Beta sees ZERO records of Tenant Alfa
            assertTrue(db.vehicleDao().listVehiclesForTenant(tenantBeta).isEmpty())
            assertTrue(db.scanSessionDao().listSessionsForVehicle(tenantBeta, vehicleAlfa.id).isEmpty())
            assertTrue(db.detectedDtcDao().listByScanSession(tenantBeta, preScanId).isEmpty())

            // Safe Mode 04 clear + immutable Room audit record
            val clearResult = clearCoordinator.executeAuditedClear(
                preClearReport = preReport,
                ignitionKoeoVerified = true,
                userAcknowledgedReadinessReset = true,
                preClearSnapshotPersisted = true
            )
            assertTrue(clearResult.clearedSuccessfully)

            val audit = repository.persistAuditedClearOfflineFirst(
                tenantId = tenantAlfa,
                vehicleId = vehicleAlfa.id,
                authorizedByUserId = userAlfa,
                preClearScanSessionId = preScanId,
                preClearReport = preReport,
                clearResult = clearResult
            )
            assertNotNull(audit.postClearScanSessionId)

            // Verify SQLite immutability triggers reject UPDATE and DELETE on local_dtc_clear_audits
            try {
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE local_dtc_clear_audits SET engine_rpm_at_clear = 900 WHERE id = '${audit.id}'"
                )
                fail("Expected SQLiteConstraintException on UPDATE of local_dtc_clear_audits")
            } catch (expected: SQLiteConstraintException) {
                assertTrue(expected.message.orEmpty().contains("IMMUTABLE_AUDIT_RECORD"))
            }

            try {
                db.openHelper.writableDatabase.execSQL(
                    "DELETE FROM local_dtc_clear_audits WHERE id = '${audit.id}'"
                )
                fail("Expected SQLiteConstraintException on DELETE of local_dtc_clear_audits")
            } catch (expected: SQLiteConstraintException) {
                assertTrue(expected.message.orEmpty().contains("IMMUTABLE_AUDIT_RECORD"))
            }

            // Persist a Trip Blackbox offline and flush idempotent outbox in strict FK causal order
            val agg = TripBlackboxAggregator(displacementLiters = 1.8)
            agg.ingestSample(LiveTelemetrySnapshot(engineRpm = 2000.0, vehicleSpeedKmh = 72.0), deltaSeconds = 50.0)
            repository.persistTripBlackboxOfflineFirst(
                tenantId = tenantAlfa,
                vehicleId = vehicleAlfa.id,
                driverId = userAlfa,
                startedAtIso = "2026-12-02T15:00:00Z",
                endedAtIso = "2026-12-02T15:00:50Z",
                digest = agg.buildDigest()
            )

            val dispatchedTables = CopyOnWriteArrayList<String>()
            var failOnce = true
            val recorderTransport = object : SupabaseRestTransport {
                override suspend fun upsertTableRow(
                    tableName: String,
                    payloadJson: String,
                    bearerAccessToken: String
                ): Result<Unit> {
                    if (failOnce && tableName == "dtc_clear_audits") {
                        failOnce = false
                        return Result.failure(IllegalStateException("Simulated transient 503"))
                    }
                    dispatchedTables.add(tableName)
                    return Result.success(Unit)
                }
            }

            val firstFlush = repository.flushPendingOutboxForTenant(
                tenantId = tenantAlfa,
                bearerAccessToken = "jwt-alfa",
                restTransport = recorderTransport
            )
            assertEquals(1, firstFlush.failed)

            val secondFlush = repository.flushPendingOutboxForTenant(
                tenantId = tenantAlfa,
                bearerAccessToken = "jwt-alfa",
                restTransport = recorderTransport
            )
            assertEquals(0, secondFlush.failed)
            assertTrue(secondFlush.synced >= 2)

            // Verify FK causal ordering: vehicles was synced before scan_sessions, before detected_dtcs, before dtc_clear_audits, before trip_blackboxes
            assertEquals("vehicles", dispatchedTables.first())
            assertEquals("trip_blackboxes", dispatchedTables.last())
            assertTrue(dispatchedTables.indexOf("scan_sessions") < dispatchedTables.indexOf("detected_dtcs"))
            assertTrue(dispatchedTables.indexOf("detected_dtcs") < dispatchedTables.indexOf("dtc_clear_audits"))
        } finally {
            wifiDriver.close()
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }
    }
}
