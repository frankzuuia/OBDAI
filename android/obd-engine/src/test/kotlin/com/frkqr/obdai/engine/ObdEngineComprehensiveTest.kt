package com.frkqr.obdai.engine

import com.frkqr.obdai.engine.blackbox.TripBlackboxAggregator
import com.frkqr.obdai.engine.clear.Mode04ClearSafetyRequest
import com.frkqr.obdai.engine.clear.SafeDtcClearCoordinator
import com.frkqr.obdai.engine.fingerprint.ScannerHandshakeOrchestrator
import com.frkqr.obdai.engine.fingerprint.ScannerProfiler
import com.frkqr.obdai.engine.model.DtcCategory
import com.frkqr.obdai.engine.model.EngineOperatingRegime
import com.frkqr.obdai.engine.model.GattCharacteristicDescriptor
import com.frkqr.obdai.engine.model.GattServiceDescriptor
import com.frkqr.obdai.engine.model.HandshakeProbeEvidence
import com.frkqr.obdai.engine.model.IgnitionType
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.model.ScannerChipsetFamily
import com.frkqr.obdai.engine.model.SystemDomain
import com.frkqr.obdai.engine.model.UrgencyLevel
import com.frkqr.obdai.engine.physics.AutomotiveThermodynamics
import com.frkqr.obdai.engine.physics.ChargingSystemSample
import com.frkqr.obdai.engine.physics.FuelTrimMatrixSample
import com.frkqr.obdai.engine.physics.OperatingRegimeInput
import com.frkqr.obdai.engine.physics.ThermalSystemSample
import com.frkqr.obdai.engine.physics.VolumetricEfficiencyInput
import com.frkqr.obdai.engine.protocol.Mode06Decoder
import com.frkqr.obdai.engine.protocol.ObdProtocolDecoder
import com.frkqr.obdai.engine.scanner.FullVehicleScanOrchestrator
import com.frkqr.obdai.engine.scanner.ScanVehicleContext
import com.frkqr.obdai.engine.transport.ObdCommandSession
import com.frkqr.obdai.engine.transport.ObdResponseStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ObdEngineComprehensiveTest {

    @Test
    fun `BG3-01 resolves all 7 BLE vendor profiles plus universal GATT heuristic and blocks SIG services`() {
        assertEquals(7, ScannerProfiler.KNOWN_BLE_OBD_PROFILES.size)
        assertEquals(
            "0000fff0-0000-1000-8000-00805f9b34fb",
            ScannerProfiler.normalizeBleUuid("FFF0")
        )

        val veepeakServices = listOf(
            GattServiceDescriptor(
                serviceUuid = "FFF0",
                characteristics = listOf(
                    GattCharacteristicDescriptor("FFF1", false, false, true, false),
                    GattCharacteristicDescriptor("FFF2", false, true, false, false)
                )
            )
        )
        val knownPipe = ScannerProfiler.resolveUniversalBleObdPipe(veepeakServices)
        assertNotNull(knownPipe)
        assertEquals("OBD_FFF0_VEEPEAK_OBDLINK_CX_CARISTA", knownPipe!!.profileName)
        assertEquals("known_vendor_profile", knownPipe.discoveryMethod)
        assertTrue(knownPipe.preferWriteWithoutResponse)

        val unknownWhiteLabelServices = listOf(
            GattServiceDescriptor(
                serviceUuid = "180F",
                characteristics = listOf(
                    GattCharacteristicDescriptor("2A19", true, true, true, true)
                )
            ),
            GattServiceDescriptor(
                serviceUuid = "12345678-1234-5678-1234-56789abcdef0",
                characteristics = listOf(
                    GattCharacteristicDescriptor(
                        "12345678-1234-5678-1234-56789abcdef1",
                        canWrite = false,
                        canWriteWithoutResponse = false,
                        canNotify = false,
                        canIndicate = true
                    ),
                    GattCharacteristicDescriptor(
                        "12345678-1234-5678-1234-56789abcdef2",
                        canWrite = true,
                        canWriteWithoutResponse = true,
                        canNotify = false,
                        canIndicate = false
                    )
                )
            )
        )
        val heuristicPipe = ScannerProfiler.resolveUniversalBleObdPipe(unknownWhiteLabelServices)
        assertNotNull(heuristicPipe)
        assertEquals("UNIVERSAL_HEURISTIC_GATT_UART", heuristicPipe!!.profileName)
        assertEquals("heuristic_gatt_probe", heuristicPipe.discoveryMethod)
        assertFalse(heuristicPipe.preferWriteWithoutResponse)

        val onlySigServices = listOf(
            GattServiceDescriptor(
                serviceUuid = "1800",
                characteristics = listOf(
                    GattCharacteristicDescriptor("2A00", true, true, true, true)
                )
            )
        )
        assertNull(ScannerProfiler.resolveUniversalBleObdPipe(onlySigServices))
    }

    @Test
    fun `BG3-01 fingerprints STN, vLinker, genuine ELM327, v15, unknown, and v21 clone survival mode`() = runBlocking {
        val stnProfile = ScannerProfiler.buildScannerExecutionProfile(
            HandshakeProbeEvidence("ELM327 v1.4b", "STN2120 v5.6.5", null, true, true, true, 14.2)
        )
        assertEquals(ScannerChipsetFamily.STN1110_STN2120, stnProfile.chipsetFamily)
        assertEquals(2, stnProfile.adaptiveTimingMode)
        assertEquals("19", stnProfile.optimalTimeoutHex)
        assertFalse(stnProfile.isSuspectV21Clone)

        val vlinkerProfile = ScannerProfiler.buildScannerExecutionProfile(
            HandshakeProbeEvidence("ELM327 v2.2", null, "vLinker MC+ MIC3322", true, true, true, 13.8)
        )
        assertEquals(ScannerChipsetFamily.MIC3322_VLINKER, vlinkerProfile.chipsetFamily)
        assertEquals(2, vlinkerProfile.adaptiveTimingMode)

        val genuineProfile = ScannerProfiler.buildScannerExecutionProfile(
            HandshakeProbeEvidence("ELM327 v2.3", null, null, true, true, true, 12.6)
        )
        assertEquals(ScannerChipsetFamily.ELM327_GENUINE, genuineProfile.chipsetFamily)
        assertEquals(1, genuineProfile.adaptiveTimingMode)
        assertEquals("32", genuineProfile.optimalTimeoutHex)

        val unknownProfile = ScannerProfiler.buildScannerExecutionProfile(
            HandshakeProbeEvidence("OBD-PRO CUSTOM", null, null, true, true, true, 12.5)
        )
        assertEquals(ScannerChipsetFamily.UNKNOWN, unknownProfile.chipsetFamily)
        assertEquals("4B", unknownProfile.optimalTimeoutHex)

        val cloneSim = DeterministicMultiEcuSimulator(
            adapterIdentity = "ELM327 v2.1",
            rejectAts0AndAtal = true,
            pin16VoltageText = "12.64V"
        )
        cloneSim.connect()
        val session = ObdCommandSession(cloneSim)
        val orchestrator = ScannerHandshakeOrchestrator(session)
        val liveCloneProfile = orchestrator.initializeAndFingerprint("6")

        assertEquals(ScannerChipsetFamily.ELM327_V21_CLONE, liveCloneProfile.chipsetFamily)
        assertTrue(liveCloneProfile.isSuspectV21Clone)
        assertFalse(liveCloneProfile.useSpacesOff)
        assertEquals(0, liveCloneProfile.adaptiveTimingMode)
        assertEquals("64", liveCloneProfile.optimalTimeoutHex)
        assertEquals(12.64, liveCloneProfile.pin16VoltageVolts)
        assertTrue(cloneSim.sentCommands.contains("ATS1"))
        assertTrue(cloneSim.sentCommands.contains("ATAT0"))
        assertTrue(cloneSim.sentCommands.contains("ATST64"))
        assertTrue(cloneSim.sentCommands.contains("ATSP6"))

        assertNull(ScannerProfiler.parseAtRvVoltage(listOf("NO DATA", "3.1V", "42.0V")))
    }

    @Test
    fun `BG3-02 executes full multi-ECU sweep decoding VIN, Freeze Frame, Modes 03-07-0A, Mode 06 UASID and UDS`() = runBlocking {
        val sim = DeterministicMultiEcuSimulator(
            adapterIdentity = "ELM327 v1.5",
            stiIdentity = "STN1110 v4.3",
            liveEngineRpm = 2200,
            pin16VoltageText = "14.15V"
        )
        sim.connect()
        val session = ObdCommandSession(sim)
        ScannerHandshakeOrchestrator(session).initializeAndFingerprint()

        val scanner = FullVehicleScanOrchestrator(session)
        val report = scanner.runFullDiagnosticSweep(
            ScanVehicleContext(displacementLiters = 2.0, hasSmartAlternatorBms = true)
        )

        assertEquals("3N1AB7AP8KY250312", report.vin)
        assertEquals("MR20DE01", report.calibrationId)
        assertTrue(report.rawEcuHeadersSeen.contains("7E8"))
        assertTrue(report.rawEcuHeadersSeen.contains("7E9"))
        assertTrue(report.supportedPidsHex.contains("0C"))
        assertEquals(EngineOperatingRegime.CLOSED_LOOP_CRUISE, report.operatingRegime)

        assertTrue(report.readiness.milCheckEngineOn)
        assertEquals(2, report.readiness.ecuReportedDtcCount)
        assertEquals(IgnitionType.SPARK_GASOLINE, report.readiness.ignitionType)
        assertTrue(report.readiness.incompleteMonitors.contains("evaporative_system"))

        assertEquals(2200.0, report.liveSnapshot.engineRpm)
        assertEquals(80.0, report.liveSnapshot.vehicleSpeedKmh)
        assertEquals(90.0, report.liveSnapshot.coolantTempC)
        assertEquals(30.0, report.liveSnapshot.intakeAirTempC)
        assertEquals(98.0, report.liveSnapshot.mapKpa)
        assertEquals(30.0, report.liveSnapshot.mafGramsPerSec)
        assertEquals(14.0, report.liveSnapshot.ecuModuleVoltagePid42)
        assertEquals(40, report.liveSnapshot.pid31KmSinceClear)
        assertEquals(30, report.liveSnapshot.pid4dMinutesMilOn)
        assertEquals(60, report.liveSnapshot.pid4eMinutesSinceClear)

        assertNotNull(report.freezeFrame)
        assertEquals("P0171", report.freezeFrame!!.triggerDtcCode)
        assertEquals(92.0, report.freezeFrame!!.coolantTempC)
        assertEquals(2400.0, report.freezeFrame!!.engineRpm)
        assertEquals(85.0, report.freezeFrame!!.vehicleSpeedKmh)

        assertEquals(3, report.activeDtcsMode03.size)
        val p0171 = report.activeDtcsMode03.first { it.code == "P0171" }
        assertEquals("ECM Motor", p0171.ecuModuleName)
        assertNotNull(p0171.mode02FreezeFrame)

        val p0700 = report.activeDtcsMode03.first { it.code == "P0700" }
        assertEquals("7E9", p0700.ecuAddress)
        assertEquals("TCM Transmisión", p0700.ecuModuleName)
        assertEquals(UrgencyLevel.HIGH_LIMIT_LOAD, p0700.urgency)

        assertEquals(1, report.pendingDtcsMode07.size)
        assertEquals("P0420", report.pendingDtcsMode07[0].code)

        assertEquals(1, report.permanentDtcsMode0A.size)
        assertEquals("P0302", report.permanentDtcsMode0A[0].code)

        assertEquals(1, report.udsExtendedDtcs.size)
        assertEquals("P0302-13", report.udsExtendedDtcs[0].code)
        assertEquals("13", report.udsExtendedDtcs[0].failureTypeByteHex)

        assertEquals(2, report.mode06Monitors.size)
        val catMon = report.mode06Monitors.first { it.obdMidHex == "21" }
        assertEquals(0.5, catMon.measuredValue)
        assertEquals("V", catMon.unitLabel)
        assertTrue(catMon.passed)

        val cyl1Misfire = report.mode06Monitors.first { it.obdMidHex == "A2" }
        assertEquals(7.0, cyl1Misfire.measuredValue)
        assertEquals("eventos", cyl1Misfire.unitLabel)
        assertTrue(cyl1Misfire.passed)
        assertTrue(cyl1Misfire.incipientAnomaly)

        val allRecords = report.allDividedFaultRecords()
        assertTrue(allRecords.any { it.category == DtcCategory.MODE_06_MONITOR && it.code == "M06-A2-0C" })
        assertTrue(report.derivedPhysics.volumetricEfficiencyPct > 70.0)
        assertEquals(0.15, report.derivedPhysics.harnessVoltageDropVolts)

        val wireJson = Json.encodeToString(report)
        assertTrue(wireJson.contains("\"closed_loop_cruise\""))
        assertTrue(wireJson.contains("\"mode_03_active\""))
        assertEquals(report, Json.decodeFromString<com.frkqr.obdai.engine.model.FullVehicleScanReport>(wireJson))

        sim.close()
        assertFalse(sim.isConnected)
    }

    @Test
    fun `BG3-02 decodes 29-bit CAN headers, C-B-U SAE J2012 domains, Diesel monitors, and Used Car Fraud vector`() {
        val cCode = ObdProtocolDecoder.decodeSaeJ2012TwoByteDtc(0x51, 0x23)!!
        assertEquals("C1123", cCode.code)
        assertEquals(SystemDomain.CHASSIS, cCode.systemDomain)
        assertTrue(cCode.isManufacturerSpecific)

        val bCode = ObdProtocolDecoder.decodeSaeJ2012TwoByteDtc(0x80, 0x10)!!
        assertEquals("B0010", bCode.code)
        assertEquals(SystemDomain.BODY, bCode.systemDomain)
        assertFalse(bCode.isManufacturerSpecific)

        val uCode = ObdProtocolDecoder.decodeSaeJ2012TwoByteDtc(0xF1, 0x00)!!
        assertEquals("U3100", uCode.code)
        assertEquals(SystemDomain.NETWORK, uCode.systemDomain)
        assertTrue(uCode.isManufacturerSpecific)

        assertNull(ObdProtocolDecoder.decodeSaeJ2012TwoByteDtc(0x00, 0x00))

        val demux29 = ObdProtocolDecoder.demultiplexIsoTpCanLines(
            listOf(
                "18DAF1100443010171",
                "18DAF118 04 43 01 07 00",
                "7EA 04 43 01 C1 23"
            )
        )
        assertEquals(3, demux29.size)
        assertEquals("ECM Motor", demux29[0].ecuModuleName)
        assertEquals("TCM Transmisión", demux29[1].ecuModuleName)
        assertEquals("Módulo Híbrido / Chasis", demux29[2].ecuModuleName)

        val dieselReadiness = ObdProtocolDecoder.decodePid0101Readiness(0x00, 0x0F, 0xEB, 0x42)
        assertEquals(IgnitionType.COMPRESSION_DIESEL, dieselReadiness.ignitionType)
        assertTrue(dieselReadiness.incompleteMonitors.contains("pm_filter_dpf"))
        assertTrue(dieselReadiness.incompleteMonitors.contains("nox_scr_aftertreatment"))

        val fraudAudit = ObdProtocolDecoder.evaluateUsedCarAuditVector(
            pid31KmSinceClear = 12,
            incompleteMonitorsCount = 3,
            permanentDtcsCount = 1,
            activeDtcsCount = 0,
            milCheckEngineOn = false
        )
        assertTrue(fraudAudit.recentClearSuspected)
        assertTrue(fraudAudit.hiddenPermanentFaultDetected)

        val signedM06 = Mode06Decoder.decodeMode06Payload(
            listOf(0x46, 0x01, 0x01, 0x8B, 0xFF, 0x9C, 0xFF, 0x38, 0x00, 0x64),
            "7E8",
            "ECM Motor"
        )
        assertEquals(1, signedM06.size)
        assertEquals(-0.1, signedM06[0].measuredValue)
        assertTrue(signedM06[0].passed)

        val failedM06 = Mode06Decoder.decodeMode06Payload(
            listOf(0x46, 0x21, 0x80, 0x0B, 0x05, 0xDC, 0x00, 0x64, 0x03, 0xE8),
            "7E8",
            "ECM Motor"
        )
        assertFalse(failedM06[0].passed)
    }

    @Test
    fun `BG3-03 enforces Mode 04 KOEO RPM==0 safety gate and runs post-clear verification detecting permanent and relatched codes`() = runBlocking {
        val blockedGate = SafeDtcClearCoordinator.validateSafetyGate(
            Mode04ClearSafetyRequest(
                engineRpm = 780.0,
                ignitionKoeo = false,
                userAcknowledgedReadinessReset = false,
                preClearSnapshotCaptured = false
            )
        )
        assertFalse(blockedGate.allowed)
        assertEquals(
            listOf(
                "IGNITION_KOEO_REQUIRED",
                "ENGINE_MUST_BE_OFF_RPM_ZERO",
                "EXPLICIT_USER_READINESS_CONFIRMATION_REQUIRED",
                "PRE_CLEAR_FORENSIC_SNAPSHOT_REQUIRED"
            ),
            blockedGate.blockReasons
        )

        val sim = DeterministicMultiEcuSimulator(
            liveEngineRpm = 850,
            hardFaultRelatchesAfterClear = true
        )
        sim.connect()
        val session = ObdCommandSession(sim)
        val scanner = FullVehicleScanOrchestrator(session)
        val clearCoordinator = SafeDtcClearCoordinator(session, scanner)

        val preScan = scanner.runFullDiagnosticSweep()
        val rejectedClear = clearCoordinator.executeAuditedClear(
            preClearReport = preScan,
            ignitionKoeoVerified = true,
            userAcknowledgedReadinessReset = true,
            preClearSnapshotPersisted = true
        )
        assertFalse(rejectedClear.clearedSuccessfully)
        assertTrue(rejectedClear.gateResult.blockReasons.contains("ENGINE_MUST_BE_OFF_RPM_ZERO"))
        assertFalse(sim.sentCommands.contains("04"))

        sim.liveEngineRpm = 0
        val acceptedClear = clearCoordinator.executeAuditedClear(
            preClearReport = preScan,
            ignitionKoeoVerified = true,
            userAcknowledgedReadinessReset = true,
            preClearSnapshotPersisted = true
        )
        assertTrue(acceptedClear.clearedSuccessfully)
        assertEquals("04", acceptedClear.clearProtocolCommand)
        assertEquals(0.0, acceptedClear.verifiedLiveRpmAtClear)
        assertTrue(acceptedClear.clearedDtcCodes.containsAll(listOf("P0171", "P0302", "P0420", "P0700")))
        assertEquals(listOf("P0302"), acceptedClear.permanentDtcsRemaining)
        assertEquals(listOf("P0118"), acceptedClear.relatchedDtcsImmediately)
        assertEquals(0, acceptedClear.postClearScanReport!!.liveSnapshot.pid31KmSinceClear)

        val udsClear = clearCoordinator.executeAuditedClear(
            preClearReport = preScan,
            ignitionKoeoVerified = true,
            userAcknowledgedReadinessReset = true,
            preClearSnapshotPersisted = true,
            useUds14Clear = true
        )
        assertTrue(udsClear.clearedSuccessfully)
        assertEquals("14FFFFFF", udsClear.clearProtocolCommand)
    }

    @Test
    fun `BG3-04 validates thermodynamic physics and TripBlackboxAggregator with zero false alarms`() {
        assertEquals(
            0.0,
            AutomotiveThermodynamics.computeVolumetricEfficiencyPct(
                VolumetricEfficiencyInput(10.0, 90.0, 25.0, 0.0, 2.0)
            )
        )

        val veHealthy = AutomotiveThermodynamics.computeVolumetricEfficiencyPct(
            VolumetricEfficiencyInput(
                mafGramsPerSec = 82.5,
                mapKpa = 99.0,
                intakeAirTempC = 27.0,
                engineRpm = 4800.0,
                displacementLiters = 2.0
            )
        )
        assertTrue(veHealthy in 88.0..92.0)

        assertEquals(
            EngineOperatingRegime.KOEO_SWITCH_ON,
            AutomotiveThermodynamics.classifyEngineOperatingRegime(
                OperatingRegimeInput(0.0, 12.0, 30.0, 0.0, false)
            )
        )
        assertEquals(
            EngineOperatingRegime.CRANKING,
            AutomotiveThermodynamics.classifyEngineOperatingRegime(
                OperatingRegimeInput(280.0, 5.0, 25.0, 0.0, false)
            )
        )
        assertEquals(
            EngineOperatingRegime.DFCO_COASTING,
            AutomotiveThermodynamics.classifyEngineOperatingRegime(
                OperatingRegimeInput(2100.0, 0.8, 90.0, 70.0, false)
            )
        )
        assertEquals(
            EngineOperatingRegime.WOT_ENRICHMENT,
            AutomotiveThermodynamics.classifyEngineOperatingRegime(
                OperatingRegimeInput(4200.0, 88.0, 92.0, 110.0, false)
            )
        )
        assertEquals(
            EngineOperatingRegime.COLD_OPEN_LOOP,
            AutomotiveThermodynamics.classifyEngineOperatingRegime(
                OperatingRegimeInput(1150.0, 14.0, 35.0, 0.0, true)
            )
        )
        assertEquals(
            EngineOperatingRegime.CLOSED_LOOP_IDLE,
            AutomotiveThermodynamics.classifyEngineOperatingRegime(
                OperatingRegimeInput(750.0, 12.0, 88.0, 0.0, true)
            )
        )

        val trimDiff = AutomotiveThermodynamics.computeFuelTrimDifferential(
            idleSample = FuelTrimMatrixSample(8.5, 14.0, 1.0, 1.5),
            load2500RpmSample = FuelTrimMatrixSample(1.5, 2.0, 1.0, 1.0)
        )
        assertEquals(22.5, trimDiff.idleTotalTrimB1Pct)
        assertEquals(3.5, trimDiff.load2500RpmTotalTrimB1Pct)
        assertEquals(19.0, trimDiff.idleToLoadDeltaPct)
        assertEquals(20.0, trimDiff.bank1ToBank2DeltaAtIdlePct)

        val bmsCharging = AutomotiveThermodynamics.evaluateChargingSystemPhysics(
            ChargingSystemSample(1800.0, 12.55, 12.6, hasSmartAlternatorBms = true, sustainedSecondsBelowThreshold = 0)
        )
        assertTrue(bmsCharging.smartAlternatorNormalEconomyWindow)
        assertFalse(bmsCharging.chargingUnderLoadConfirmedFault)

        val mappedThermostat = AutomotiveThermodynamics.evaluateThermalSystemPhysics(
            ThermalSystemSample(103.5, 0.5, 90.0, hasMappedThermostat = true)
        )
        assertTrue(mappedThermostat.mappedThermostatNormalHighWindow)
        assertFalse(mappedThermostat.thermalRunawaySuspected)
        assertFalse(mappedThermostat.criticalOverheatConfirmed)

        val blackbox = TripBlackboxAggregator(
            displacementLiters = 2.0,
            hasSmartAlternatorBms = true,
            hasMappedThermostat = true
        )

        // Normal BMS (12.55V), Mapped Thermostat (103°C), DFCO coasting, and WOT pull => ZERO false alerts!
        assertTrue(
            blackbox.ingestSample(
                LiveTelemetrySnapshot(
                    engineRpm = 2100.0,
                    vehicleSpeedKmh = 90.0,
                    coolantTempC = 103.0,
                    intakeAirTempC = 28.0,
                    mapKpa = 30.0,
                    mafGramsPerSec = 4.0,
                    throttlePositionPct = 0.5,
                    closedLoopActive = false,
                    pin16BatteryVoltage = 12.55,
                    ecuModuleVoltagePid42 = 12.55
                ),
                deltaSeconds = 10.0
            ).isEmpty()
        )
        assertTrue(
            blackbox.ingestSample(
                LiveTelemetrySnapshot(
                    engineRpm = 4500.0,
                    vehicleSpeedKmh = 110.0,
                    coolantTempC = 96.0,
                    intakeAirTempC = 29.0,
                    mapKpa = 98.0,
                    mafGramsPerSec = 78.0,
                    throttlePositionPct = 85.0,
                    closedLoopActive = false,
                    pin16BatteryVoltage = 14.1,
                    ecuModuleVoltagePid42 = 14.0
                ),
                deltaSeconds = 5.0
            ).isEmpty()
        )

        // Real sustained undercharge (< 12.1V for 22s at 1500 RPM) + Critical overheat (113°C for 12s)
        val faultAlerts = blackbox.ingestSample(
            LiveTelemetrySnapshot(
                engineRpm = 1500.0,
                vehicleSpeedKmh = 60.0,
                coolantTempC = 113.0,
                intakeAirTempC = 35.0,
                mapKpa = 65.0,
                mafGramsPerSec = 18.0,
                throttlePositionPct = 22.0,
                closedLoopActive = true,
                pin16BatteryVoltage = 11.6,
                ecuModuleVoltagePid42 = 11.5
            ),
            deltaSeconds = 22.0
        )
        assertEquals(2, faultAlerts.size)
        val digest = blackbox.buildDigest()
        assertEquals(3, digest.sampleCount)
        assertEquals(1, digest.dfcoEventsCount)
        assertEquals(1, digest.wotEventsCount)
        assertTrue(digest.distanceKm > 0.5)
        assertEquals(11.5, digest.minBatteryVoltage)
    }

    @Test
    fun `BG3-05 enforces Mutex serialization, bus error classification, timeout, and 8KB overflow guard`() = runBlocking {
        val sim = DeterministicMultiEcuSimulator(liveEngineRpm = 900)
        sim.connect()
        val session = ObdCommandSession(sim, defaultTimeoutMs = 150L, maxResponseBytes = 512)

        val concurrentResults = (1..8).map {
            async { session.execute("010C") }
        }.awaitAll()

        assertTrue(concurrentResults.all { it.isPositive })
        assertEquals(1, sim.maxConcurrentInFlightSeen)

        sim.customOverrides["0199"] = "CAN ERROR\r>"
        assertEquals(ObdResponseStatus.CAN_ERROR, session.execute("0199").status)

        sim.customOverrides["0198"] = "BUFFER FULL\r>"
        assertEquals(ObdResponseStatus.BUFFER_FULL, session.execute("0198").status)

        sim.customOverrides["0197"] = "UNABLE TO CONNECT\r>"
        assertEquals(ObdResponseStatus.UNABLE_TO_CONNECT, session.execute("0197").status)

        sim.customOverrides["0196"] = "STOPPED\r>"
        assertEquals(ObdResponseStatus.STOPPED, session.execute("0196").status)

        sim.customOverrides["0195"] = "?\r>"
        assertEquals(ObdResponseStatus.SYNTAX_ERROR, session.execute("0195").status)

        sim.simulateTimeoutOnCommand = "0194"
        assertEquals(ObdResponseStatus.TIMEOUT, session.execute("0194", timeoutMs = 40L).status)
        sim.simulateTimeoutOnCommand = null

        sim.simulateInfiniteFloodOnCommand = "0193"
        assertEquals(
            ObdResponseStatus.OVERFLOW_GUARD_TRIGGERED,
            session.execute("0193", timeoutMs = 500L).status
        )
        sim.simulateInfiniteFloodOnCommand = null

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { session.execute("   \r\n ; ") }
        }
    }
}
