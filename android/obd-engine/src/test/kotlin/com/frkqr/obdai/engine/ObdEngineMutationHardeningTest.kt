package com.frkqr.obdai.engine

import com.frkqr.obdai.engine.blackbox.TripBlackboxAggregator
import com.frkqr.obdai.engine.clear.SafeDtcClearCoordinator
import com.frkqr.obdai.engine.fingerprint.ScannerHandshakeOrchestrator
import com.frkqr.obdai.engine.fingerprint.ScannerProfiler
import com.frkqr.obdai.engine.model.DtcCategory
import com.frkqr.obdai.engine.model.EngineOperatingRegime
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.model.Mode02FreezeFrameSnapshot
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
import com.frkqr.obdai.engine.transport.ObdCommandSession
import com.frkqr.obdai.engine.transport.ObdResponseStatus
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ObdEngineMutationHardeningTest {

    @Test
    fun `kills Mode06Decoder scaling, monitor naming, and boundary mutants`() {
        assertEquals("Monitor OBDMID $00", Mode06Decoder.resolveMonitorName(0x00))
        assertEquals("Sensor O2 Banco 1 Sensor 1", Mode06Decoder.resolveMonitorName(0x01))
        assertEquals("Sensor O2 Banco 1 Sensor 2", Mode06Decoder.resolveMonitorName(0x02))
        assertEquals("Sensor O2 Banco 2 Sensor 1", Mode06Decoder.resolveMonitorName(0x03))
        assertEquals("Sensor O2 Banco 2 Sensor 2", Mode06Decoder.resolveMonitorName(0x04))
        assertEquals("Monitor OBDMID $05", Mode06Decoder.resolveMonitorName(0x05))
        assertEquals("Monitor OBDMID $20", Mode06Decoder.resolveMonitorName(0x20))
        assertEquals("Eficiencia Catalizador Banco 1", Mode06Decoder.resolveMonitorName(0x21))
        assertEquals("Eficiencia Catalizador Banco 4", Mode06Decoder.resolveMonitorName(0x24))
        assertEquals("Monitor OBDMID $25", Mode06Decoder.resolveMonitorName(0x25))
        assertEquals("Monitor OBDMID $30", Mode06Decoder.resolveMonitorName(0x30))
        assertEquals("Monitor Flujo EGR Bloque 1", Mode06Decoder.resolveMonitorName(0x31))
        assertEquals("Monitor Flujo EGR Bloque 4", Mode06Decoder.resolveMonitorName(0x34))
        assertEquals("Monitor OBDMID $35", Mode06Decoder.resolveMonitorName(0x35))
        assertEquals("Monitor OBDMID $39", Mode06Decoder.resolveMonitorName(0x39))
        assertEquals("Monitor Fuga EVAP (3A)", Mode06Decoder.resolveMonitorName(0x3A))
        assertEquals("Monitor Fuga EVAP (3D)", Mode06Decoder.resolveMonitorName(0x3D))
        assertEquals("Monitor OBDMID $3E", Mode06Decoder.resolveMonitorName(0x3E))
        assertEquals("Monitor General de Misfire", Mode06Decoder.resolveMonitorName(0xA1))
        assertEquals("Conteo Misfire Cilindro 1", Mode06Decoder.resolveMonitorName(0xA2))
        assertEquals("Conteo Misfire Cilindro 12", Mode06Decoder.resolveMonitorName(0xAD))
        assertEquals("Monitor OBDMID \$AE", Mode06Decoder.resolveMonitorName(0xAE))

        assertTrue(Mode06Decoder.decodeMode06Payload(listOf(0x46, 1, 2, 3, 4, 5, 6, 7, 8), "7E8", "ECM").isEmpty())
        assertTrue(Mode06Decoder.decodeMode06Payload(listOf(0x41, 1, 2, 3, 4, 5, 6, 7, 8, 9), "7E8", "ECM").isEmpty())

        val multiRecord = Mode06Decoder.decodeMode06Payload(
            listOf(
                0x46,
                0x21, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                0x01, 0x01, 0x01, 0x01, 0x02, 0x00, 0x00, 0x02, 0x00,
                0x02, 0x01, 0x07, 0x00, 0x08, 0x00, 0x00, 0x00, 0x10,
                0x03, 0x01, 0x0A, 0x00, 0x0A, 0x00, 0x00, 0x00, 0x64,
                0x04, 0x01, 0x10, 0x00, 0x14, 0x00, 0x00, 0x00, 0x64,
                0x31, 0x01, 0x11, 0x00, 0x03, 0x00, 0x00, 0x00, 0x0A,
                0x32, 0x01, 0x16, 0x03, 0xE8, 0x00, 0x00, 0x07, 0xD0,
                0x33, 0x01, 0x1E, 0x27, 0x10, 0x00, 0x00, 0x4E, 0x20,
                0x3A, 0x01, 0x8A, 0xFF, 0xF6, 0xFF, 0x9C, 0x00, 0x64,
                0x3B, 0x01, 0x96, 0xFF, 0xCE, 0xFF, 0x00, 0x00, 0x64,
                0x3C, 0x01, 0xFE, 0xFF, 0x9C, 0xFE, 0x00, 0x01, 0x00,
                0x3D, 0x01, 0x55, 0x00, 0x09, 0xFF, 0xFF, 0xFF, 0xFF,
                0x22, 0x01, 0xD5, 0xFF, 0xFB, 0x00, 0x0A, 0x00, 0x05
            ),
            "7E8",
            "ECM Motor"
        )
        assertEquals(12, multiRecord.size)
        assertEquals(258.0, multiRecord[0].measuredValue)
        assertEquals(2.0, multiRecord[1].measuredValue)
        assertEquals(1.22, multiRecord[2].measuredValue)
        assertEquals(20.0, multiRecord[3].measuredValue)
        assertEquals(300.0, multiRecord[4].measuredValue)
        assertEquals(60.0, multiRecord[5].measuredValue)
        assertEquals(0.305, multiRecord[6].measuredValue)
        assertEquals(-1.22, multiRecord[7].measuredValue)
        assertEquals(-5.0, multiRecord[8].measuredValue)
        assertEquals(-1.0, multiRecord[9].measuredValue)
        assertTrue(multiRecord[10].passed)
        assertEquals(-5.0, multiRecord[11].measuredValue)
        assertFalse(multiRecord[11].passed)

        // Near-upper-threshold (< 15% span) vs comfortable middle
        val nearUpper = Mode06Decoder.decodeMode06Payload(
            listOf(0x46, 0x21, 0x01, 0x01, 0x00, 0x5A, 0x00, 0x00, 0x00, 0x64),
            "7E8",
            "ECM"
        )[0]
        assertTrue(nearUpper.incipientAnomaly)

        val comfortableMid = Mode06Decoder.decodeMode06Payload(
            listOf(0x46, 0x21, 0x01, 0x01, 0x00, 0x32, 0x00, 0x00, 0x00, 0x64),
            "7E8",
            "ECM"
        )[0]
        assertFalse(comfortableMid.incipientAnomaly)

        val nearLower = Mode06Decoder.decodeMode06Payload(
            listOf(0x46, 0x21, 0x01, 0x01, 0x00, 0x1E, 0x00, 0x14, 0x00, 0x78),
            "7E8",
            "ECM"
        )[0]
        assertTrue(nearLower.incipientAnomaly)
    }

    @Test
    fun `kills ObdProtocolDecoder scalar math, urgency, Mode09 ASCII, ISO-TP state reset, and readiness mutants`() {
        assertEquals(UrgencyLevel.CRITICAL_STOP_NOW, ObdProtocolDecoder.classifyDefaultDtcUrgency("P0217", DtcCategory.MODE_03_ACTIVE))
        assertEquals(UrgencyLevel.CRITICAL_STOP_NOW, ObdProtocolDecoder.classifyDefaultDtcUrgency("P0520", DtcCategory.MODE_03_ACTIVE))
        assertEquals(UrgencyLevel.CRITICAL_STOP_NOW, ObdProtocolDecoder.classifyDefaultDtcUrgency("P0524", DtcCategory.MODE_03_ACTIVE))
        assertEquals(UrgencyLevel.HIGH_LIMIT_LOAD, ObdProtocolDecoder.classifyDefaultDtcUrgency("P0301", DtcCategory.MODE_07_PENDING))
        assertEquals(UrgencyLevel.HIGH_LIMIT_LOAD, ObdProtocolDecoder.classifyDefaultDtcUrgency("U0001", DtcCategory.MODE_07_PENDING))
        assertEquals(UrgencyLevel.HIGH_LIMIT_LOAD, ObdProtocolDecoder.classifyDefaultDtcUrgency("U0100", DtcCategory.MODE_07_PENDING))
        assertEquals(UrgencyLevel.SAFE_MONITOR, ObdProtocolDecoder.classifyDefaultDtcUrgency("P0420", DtcCategory.MODE_07_PENDING))
        assertEquals(UrgencyLevel.CAUTION_SERVICE_SOON, ObdProtocolDecoder.classifyDefaultDtcUrgency("P0420", DtcCategory.MODE_03_ACTIVE))

        assertNull(ObdProtocolDecoder.decodeLivePidScalar(0x05, emptyList()))
        assertNull(ObdProtocolDecoder.decodeLivePidScalar(0x99, listOf(10)))
        assertNull(ObdProtocolDecoder.decodeLivePidScalar(0x0C, listOf(10)))
        assertNull(ObdProtocolDecoder.decodeLivePidScalar(0x10, listOf(10)))
        assertNull(ObdProtocolDecoder.decodeLivePidScalar(0x31, listOf(10)))
        assertNull(ObdProtocolDecoder.decodeLivePidScalar(0x42, listOf(10)))

        assertEquals(20.0, ObdProtocolDecoder.decodeLivePidScalar(0x04, listOf(51)))
        assertEquals(100.0, ObdProtocolDecoder.decodeLivePidScalar(0x11, listOf(255)))
        assertEquals(-40.0, ObdProtocolDecoder.decodeLivePidScalar(0x05, listOf(0)))
        assertEquals(25.0, ObdProtocolDecoder.decodeLivePidScalar(0x06, listOf(160)))
        assertEquals(-25.0, ObdProtocolDecoder.decodeLivePidScalar(0x07, listOf(96)))
        assertEquals(1000.0, ObdProtocolDecoder.decodeLivePidScalar(0x0C, listOf(0x0F, 0xA0)))
        assertEquals(12.5, ObdProtocolDecoder.decodeLivePidScalar(0x10, listOf(0x04, 0xE2)))
        assertEquals(258.0, ObdProtocolDecoder.decodeLivePidScalar(0x31, listOf(0x01, 0x02)))
        assertEquals(13.5, ObdProtocolDecoder.decodeLivePidScalar(0x42, listOf(0x34, 0xBC)))

        assertNull(ObdProtocolDecoder.decodeMode09AsciiString(listOf(0x49, 0x02, 0x01), 0x02))
        assertNull(ObdProtocolDecoder.decodeMode09AsciiString(listOf(0x41, 0x02, 0x01, 0x41), 0x02))
        assertNull(ObdProtocolDecoder.decodeMode09AsciiString(listOf(0x49, 0x04, 0x01, 0x41), 0x02))
        assertNull(ObdProtocolDecoder.decodeMode09AsciiString(listOf(0x49, 0x02, 0x01, 32, 127), 0x02))
        assertEquals("!A~", ObdProtocolDecoder.decodeMode09AsciiString(listOf(0x49, 0x02, 0x01, 32, 33, 65, 126, 127), 0x02))

        assertTrue(ObdProtocolDecoder.decodeModeDtcPayload(emptyList(), 0x43, "7E8", "ECM", DtcCategory.MODE_03_ACTIVE).isEmpty())
        assertTrue(ObdProtocolDecoder.decodeModeDtcPayload(listOf(0x47, 0x01, 0x01, 0x71), 0x43, "7E8", "ECM", DtcCategory.MODE_03_ACTIVE).isEmpty())

        val oddFrameDtcs = ObdProtocolDecoder.decodeModeDtcPayload(
            payloadBytes = listOf(0x43, 0x01, 0x71, 0x03, 0x02),
            expectedPositiveServiceByte = 0x43,
            ecuHeader = "7E8",
            ecuModuleName = "ECM Motor",
            category = DtcCategory.MODE_03_ACTIVE,
            freezeFrame = Mode02FreezeFrameSnapshot(triggerDtcCode = "P0302")
        )
        assertEquals(2, oddFrameDtcs.size)
        assertNull(oddFrameDtcs[0].mode02FreezeFrame)
        assertNotNull(oddFrameDtcs[1].mode02FreezeFrame)

        assertTrue(ObdProtocolDecoder.decodeUdsService19Payload(listOf(0x59, 0x02, 0xAF, 1, 2, 3), "7E8", "ECM").isEmpty())
        val udsMulti = ObdProtocolDecoder.decodeUdsService19Payload(
            listOf(
                0x59, 0x02, 0xAF,
                0x00, 0x00, 0x00, 0x00,
                0x01, 0x71, 0x11, 0x08,
                0x04, 0x20, 0x12, 0x04
            ),
            "7E8",
            "ECM"
        )
        assertEquals(2, udsMulti.size)
        assertEquals(UrgencyLevel.CAUTION_SERVICE_SOON, udsMulti[0].urgency)
        assertEquals(UrgencyLevel.SAFE_MONITOR, udsMulti[1].urgency)

        // Consecutive ISO-TP multi-frame messages on the SAME ECU header (verifies buffer.clear() & expectedLength reset!)
        val twoMultiFramesSameEcu = ObdProtocolDecoder.demultiplexIsoTpCanLines(
            listOf(
                "7E8",
                "ZZZ 02 43 00",
                "7E8 00 43 00",
                "7E8 10 08 49 04 01 41 42 43",
                "7E8 21 44 45 00 00 00 00 00",
                "7E8 22 99 99 99 99 99 99 99",
                "7E8 10 08 49 04 01 58 59 5A",
                "7E8 21 31 32 00 00 00 00 00"
            )
        )
        assertEquals(2, twoMultiFramesSameEcu.size)
        assertEquals("ABCDE", ObdProtocolDecoder.decodeMode09AsciiString(twoMultiFramesSameEcu[0].payloadBytes, 0x04))
        assertEquals("XYZ12", ObdProtocolDecoder.decodeMode09AsciiString(twoMultiFramesSameEcu[1].payloadBytes, 0x04))

        assertTrue(ObdProtocolDecoder.decodeSupportedPidsBitmap(listOf(0x41, 0x00, 1, 2, 3), 0).isEmpty())
        val singlePid01 = ObdProtocolDecoder.decodeSupportedPidsBitmap(listOf(0x41, 0x00, 0x80, 0x00, 0x00, 0x01), 0)
        assertEquals(listOf("01", "20"), singlePid01)

        val readinessExact = ObdProtocolDecoder.decodePid0101Readiness(0x83, 0x11, 0x01, 0x00)
        assertTrue(readinessExact.milCheckEngineOn)
        assertEquals(3, readinessExact.ecuReportedDtcCount)
        assertEquals(2, readinessExact.supportedMonitorsCount)
        assertEquals(listOf("misfire"), readinessExact.incompleteMonitors)

        assertFalse(ObdProtocolDecoder.evaluateUsedCarAuditVector(80, 2, 0, 0, false).recentClearSuspected)
        assertTrue(ObdProtocolDecoder.evaluateUsedCarAuditVector(79, 2, 0, 0, false).recentClearSuspected)
        assertFalse(ObdProtocolDecoder.evaluateUsedCarAuditVector(79, 1, 0, 0, false).recentClearSuspected)
        assertTrue(ObdProtocolDecoder.evaluateUsedCarAuditVector(null, 3, 0, 0, false).recentClearSuspected)
        assertFalse(ObdProtocolDecoder.evaluateUsedCarAuditVector(10, 5, 2, 1, true).recentClearSuspected)
        assertFalse(ObdProtocolDecoder.evaluateUsedCarAuditVector(10, 5, 2, 1, true).hiddenPermanentFaultDetected)
    }

    @Test
    fun `kills AutomotiveThermodynamics, TripBlackboxAggregator, Clear, and Profiler exact boundary mutants`() = runBlocking {
        assertEquals(0.0, AutomotiveThermodynamics.computeVolumetricEfficiencyPct(VolumetricEfficiencyInput(10.0, 90.0, 25.0, 1000.0, 0.0)))
        assertEquals(0.0, AutomotiveThermodynamics.computeVolumetricEfficiencyPct(VolumetricEfficiencyInput(10.0, 0.0, 25.0, 1000.0, 2.0)))
        assertEquals(0.0, AutomotiveThermodynamics.computeVolumetricEfficiencyPct(VolumetricEfficiencyInput(-0.01, 90.0, 25.0, 1000.0, 2.0)))
        assertEquals(0.0, AutomotiveThermodynamics.computeVolumetricEfficiencyPct(VolumetricEfficiencyInput(0.0, 90.0, 25.0, 1000.0, 2.0)))
        assertEquals(0.0, AutomotiveThermodynamics.computeVolumetricEfficiencyPct(VolumetricEfficiencyInput(10.0, 90.0, -123.15, 1000.0, 2.0)))
        assertTrue(AutomotiveThermodynamics.computeVolumetricEfficiencyPct(VolumetricEfficiencyInput(10.0, 90.0, -122.0, 1000.0, 2.0)) > 0.0)

        assertEquals(EngineOperatingRegime.CRANKING, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(0.1, 0.0, 80.0, 0.0, true)))
        assertEquals(EngineOperatingRegime.CLOSED_LOOP_IDLE, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(420.0, 10.0, 80.0, 3.0, true)))
        assertEquals(EngineOperatingRegime.CLOSED_LOOP_IDLE, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(1050.0, 10.0, 80.0, 3.0, true)))
        assertEquals(EngineOperatingRegime.CLOSED_LOOP_CRUISE, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(1050.1, 10.0, 80.0, 3.0, true)))
        assertEquals(EngineOperatingRegime.CLOSED_LOOP_CRUISE, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(900.0, 10.0, 80.0, 3.1, true)))
        assertEquals(EngineOperatingRegime.COLD_OPEN_LOOP, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(900.0, 10.0, 54.9, 0.0, true)))
        assertEquals(EngineOperatingRegime.CLOSED_LOOP_IDLE, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(900.0, 10.0, 55.0, 0.0, true)))
        assertEquals(EngineOperatingRegime.DFCO_COASTING, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(1450.0, 1.5, 85.0, 25.0, false)))
        assertEquals(EngineOperatingRegime.COLD_OPEN_LOOP, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(1449.9, 1.5, 85.0, 25.0, false)))
        assertEquals(EngineOperatingRegime.COLD_OPEN_LOOP, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(1450.0, 1.6, 85.0, 25.0, false)))
        assertEquals(EngineOperatingRegime.COLD_OPEN_LOOP, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(1450.0, 1.5, 85.0, 24.9, false)))
        assertEquals(EngineOperatingRegime.DFCO_COASTING, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(900.0, 10.0, 85.0, 10.0, true, fuelCutDecelActive = true)))
        assertEquals(EngineOperatingRegime.WOT_ENRICHMENT, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(3000.0, 78.0, 85.0, 80.0, false)))
        assertEquals(EngineOperatingRegime.COLD_OPEN_LOOP, AutomotiveThermodynamics.classifyEngineOperatingRegime(OperatingRegimeInput(3000.0, 77.9, 85.0, 80.0, false)))

        assertNull(AutomotiveThermodynamics.computeFuelTrimDifferential(FuelTrimMatrixSample(1.0, 2.0), FuelTrimMatrixSample(0.0, 1.0)).bank1ToBank2DeltaAtIdlePct)

        val noPid42Charge = AutomotiveThermodynamics.evaluateChargingSystemPhysics(
            ChargingSystemSample(800.0, 12.09, null, hasSmartAlternatorBms = true, sustainedSecondsBelowThreshold = 20)
        )
        assertNull(noPid42Charge.harnessVoltageDropVolts)
        assertTrue(noPid42Charge.chargingUnderLoadConfirmedFault)
        assertFalse(
            AutomotiveThermodynamics.evaluateChargingSystemPhysics(
                ChargingSystemSample(799.9, 12.0, null, false, 20)
            ).chargingUnderLoadConfirmedFault
        )
        assertFalse(
            AutomotiveThermodynamics.evaluateChargingSystemPhysics(
                ChargingSystemSample(800.0, 12.1, null, false, 20)
            ).chargingUnderLoadConfirmedFault
        )
        assertFalse(
            AutomotiveThermodynamics.evaluateChargingSystemPhysics(
                ChargingSystemSample(800.0, 12.0, null, false, 19)
            ).chargingUnderLoadConfirmedFault
        )
        assertTrue(
            AutomotiveThermodynamics.evaluateChargingSystemPhysics(
                ChargingSystemSample(650.0, 12.3, null, true, 0)
            ).smartAlternatorNormalEconomyWindow
        )
        assertTrue(
            AutomotiveThermodynamics.evaluateChargingSystemPhysics(
                ChargingSystemSample(650.0, 13.1, null, true, 0)
            ).smartAlternatorNormalEconomyWindow
        )
        assertFalse(
            AutomotiveThermodynamics.evaluateChargingSystemPhysics(
                ChargingSystemSample(649.9, 12.5, null, true, 0)
            ).smartAlternatorNormalEconomyWindow
        )

        assertTrue(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(110.0, 0.0, 50.0, true)).criticalOverheatConfirmed)
        assertFalse(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(109.9, 0.0, 50.0, true)).criticalOverheatConfirmed)
        assertTrue(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(98.0, 2.5, 50.0, true)).mappedThermostatNormalHighWindow)
        assertTrue(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(106.5, 2.5, 50.0, true)).mappedThermostatNormalHighWindow)
        assertFalse(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(97.9, 2.5, 50.0, true)).mappedThermostatNormalHighWindow)
        assertFalse(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(106.6, 2.5, 50.0, true)).mappedThermostatNormalHighWindow)
        assertFalse(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(102.0, 2.6, 50.0, true)).mappedThermostatNormalHighWindow)
        assertTrue(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(104.0, 4.0, 50.0, false)).thermalRunawaySuspected)
        assertFalse(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(103.9, 4.0, 50.0, false)).thermalRunawaySuspected)
        assertFalse(AutomotiveThermodynamics.evaluateThermalSystemPhysics(ThermalSystemSample(104.0, 3.9, 50.0, false)).thermalRunawaySuspected)

        val emptyBox = TripBlackboxAggregator(2.0)
        assertTrue(emptyBox.ingestSample(LiveTelemetrySnapshot(), 0.0).isEmpty())
        assertEquals(0.0, emptyBox.buildDigest().maxCoolantTempC)
        assertEquals(0.0, emptyBox.buildDigest().avgVolumetricEfficiencyPct)
        emptyBox.ingestSample(LiveTelemetrySnapshot(coolantTempC = 99.0), 5.0)
        val runawayAlerts = emptyBox.ingestSample(LiveTelemetrySnapshot(coolantTempC = 105.0), 10.0)
        assertEquals(1, runawayAlerts.size)
        assertEquals("THERMAL_RUNAWAY_SUSPECTED", runawayAlerts[0].alertCode)

        assertEquals(5.0, ScannerProfiler.parseAtRvVoltage(listOf("5.0V")))
        assertEquals(36.0, ScannerProfiler.parseAtRvVoltage(listOf("36.0V")))
        assertNull(ScannerProfiler.parseAtRvVoltage(listOf("4.99V", "36.01V")))

        val sim = DeterministicMultiEcuSimulator(adapterIdentity = "ELM327 v1.5", rejectAts0AndAtal = false, liveEngineRpm = 0)
        sim.connect()
        val session = ObdCommandSession(sim)
        val nonCloneProfile = ScannerHandshakeOrchestrator(session).initializeAndFingerprint("0")
        assertTrue(nonCloneProfile.useSpacesOff)
        assertFalse(sim.sentCommands.contains("ATS1"))

        val scanOrchestrator = FullVehicleScanOrchestrator(session)
        val pre = scanOrchestrator.runFullDiagnosticSweep()
        sim.customOverrides["04"] = "NO DATA\r>"
        val failedClear = SafeDtcClearCoordinator(session, scanOrchestrator).executeAuditedClear(
            preClearReport = pre,
            ignitionKoeoVerified = true,
            userAcknowledgedReadinessReset = true,
            preClearSnapshotPersisted = true
        )
        assertFalse(failedClear.clearedSuccessfully)

        sim.customOverrides["0191"] = "0191\rBUS INIT: ...OK\r7E8 03 41 05 82\r>"
        val echoFiltered = session.execute("0191")
        assertEquals(ObdResponseStatus.OK, echoFiltered.status)
        assertEquals(listOf("7E8 03 41 05 82"), echoFiltered.lines)
    }

    @Test
    fun `kills TripBlackboxAggregator exact math, UDS bitflags, Handshake flags, and minimal ECU defaults`() = runBlocking {
        assertNull(ObdProtocolDecoder.decodeUdsService19Dtc(0x00, 0x00, 0x13, 0xFF))

        val udsBit0 = ObdProtocolDecoder.decodeUdsService19Dtc(0x01, 0x71, 0x13, 0x01)!!
        assertEquals("P0171", udsBit0.baseCode)
        assertEquals("017113", udsBit0.rawHex)
        assertEquals(0x01, udsBit0.statusMask)
        assertTrue(udsBit0.testFailed)
        assertFalse(udsBit0.pendingDtc)
        assertFalse(udsBit0.confirmedDtc)
        assertFalse(udsBit0.warningIndicatorRequested)

        val udsBit2 = ObdProtocolDecoder.decodeUdsService19Dtc(0x01, 0x71, 0x13, 0x04)!!
        assertFalse(udsBit2.testFailed)
        assertTrue(udsBit2.pendingDtc)
        assertFalse(udsBit2.confirmedDtc)
        assertFalse(udsBit2.warningIndicatorRequested)

        val udsBit3 = ObdProtocolDecoder.decodeUdsService19Dtc(0x01, 0x71, 0x13, 0x08)!!
        assertFalse(udsBit3.testFailed)
        assertFalse(udsBit3.pendingDtc)
        assertTrue(udsBit3.confirmedDtc)
        assertFalse(udsBit3.warningIndicatorRequested)

        val udsBit7 = ObdProtocolDecoder.decodeUdsService19Dtc(0x01, 0x71, 0x13, 0x80)!!
        assertFalse(udsBit7.testFailed)
        assertFalse(udsBit7.pendingDtc)
        assertFalse(udsBit7.confirmedDtc)
        assertTrue(udsBit7.warningIndicatorRequested)

        val agg = TripBlackboxAggregator(displacementLiters = 2.0)
        // Sample 1: WOT, 72 km/h for 50s => 1.00 km
        agg.ingestSample(
            LiveTelemetrySnapshot(
                engineRpm = 3000.0,
                vehicleSpeedKmh = 72.0,
                coolantTempC = 95.0,
                intakeAirTempC = 25.0,
                mapKpa = 95.0,
                mafGramsPerSec = 50.0,
                throttlePositionPct = 85.0,
                closedLoopActive = false,
                pin16BatteryVoltage = 14.2
            ),
            deltaSeconds = 50.0
        )
        // Sample 2: Consecutive WOT (must NOT increment wotEventsCount), 36 km/h for 50s => +0.50 km
        agg.ingestSample(
            LiveTelemetrySnapshot(
                engineRpm = 2400.0,
                vehicleSpeedKmh = 36.0,
                coolantTempC = 91.0,
                intakeAirTempC = 25.0,
                mapKpa = 85.0,
                mafGramsPerSec = 36.0,
                throttlePositionPct = 82.0,
                closedLoopActive = false,
                pin16BatteryVoltage = 13.9
            ),
            deltaSeconds = 50.0
        )
        // Sample 3 & 4: Consecutive DFCO (must count dfcoEventsCount == 1) + low RPM VE skip
        agg.ingestSample(
            LiveTelemetrySnapshot(
                engineRpm = 1800.0,
                vehicleSpeedKmh = 36.0,
                coolantTempC = 90.0,
                throttlePositionPct = 0.0,
                closedLoopActive = false
            ),
            deltaSeconds = 10.0
        )
        agg.ingestSample(
            LiveTelemetrySnapshot(
                engineRpm = 1600.0,
                vehicleSpeedKmh = 36.0,
                coolantTempC = 90.0,
                throttlePositionPct = 0.0,
                closedLoopActive = false
            ),
            deltaSeconds = 10.0
        )
        agg.ingestSample(
            LiveTelemetrySnapshot(
                engineRpm = 500.0,
                vehicleSpeedKmh = 0.0,
                coolantTempC = 90.0,
                mafGramsPerSec = 3.0,
                closedLoopActive = true
            ),
            deltaSeconds = 10.0
        )

        val digest = agg.buildDigest()
        assertEquals(5, digest.sampleCount)
        assertEquals(130, digest.durationSeconds)
        assertEquals(1.7, digest.distanceKm)
        assertEquals(3000.0, digest.maxRpm)
        assertEquals(72.0, digest.maxSpeedKmh)
        assertEquals(95.0, digest.maxCoolantTempC)
        assertEquals(13.9, digest.minBatteryVoltage)
        assertEquals(1, digest.wotEventsCount)
        assertEquals(1, digest.dfcoEventsCount)
        assertEquals(90.36, digest.avgVolumetricEfficiencyPct)

        // Verify thermal rise rate exact dECT/dt string & voltage alert string
        val alertBox = TripBlackboxAggregator(displacementLiters = 2.0)
        alertBox.ingestSample(LiveTelemetrySnapshot(engineRpm = 1200.0, coolantTempC = 100.0, pin16BatteryVoltage = 11.8), 10.0)
        val triggered = alertBox.ingestSample(LiveTelemetrySnapshot(engineRpm = 1200.0, coolantTempC = 105.0, pin16BatteryVoltage = 11.8), 10.0)
        assertEquals(2, triggered.size)
        assertTrue(triggered.any { it.summaryTechnical.contains("11.8V") && it.summaryTechnical.contains("20s") })
        assertTrue(triggered.any { it.summaryTechnical.contains("dECT/dt=30.0°C/min") })

        assertEquals(13.46, ScannerProfiler.parseAtRvVoltage(listOf("BAT=13.456..9V")))

        // Minimal ECU returning NO DATA everywhere exercises all safe fallback defaults
        val emptySim = DeterministicMultiEcuSimulator()
        emptySim.connect()
        for (cmd in listOf("0100", "0120", "0140", "0902", "0904", "0101", "0103", "010C", "0105", "010F", "010B", "020200", "03", "07", "0A", "1902AF", "0621", "06A2")) {
            emptySim.customOverrides[cmd] = "NO DATA\r>"
        }
        val emptySession = ObdCommandSession(emptySim)
        val emptyReport = FullVehicleScanOrchestrator(emptySession).runFullDiagnosticSweep()
        assertNull(emptyReport.vin)
        assertNull(emptyReport.calibrationId)
        assertNull(emptyReport.freezeFrame)
        assertFalse(emptyReport.readiness.milCheckEngineOn)
        assertFalse(emptyReport.liveSnapshot.closedLoopActive)
        assertEquals(0.0, emptyReport.liveSnapshot.engineRpm)
        assertEquals(25.0, emptyReport.liveSnapshot.coolantTempC)
        assertEquals(25.0, emptyReport.liveSnapshot.intakeAirTempC)
        assertEquals(100.0, emptyReport.liveSnapshot.mapKpa)

        // BLE pipe edge cases: reversed FFF0 (canWrite=true -> preferWriteWithoutResponse=false), broken FFF0 falling through, and heuristic writeWithoutResponse=true
        val reversedFff0 = ScannerProfiler.resolveUniversalBleObdPipe(
            listOf(
                com.frkqr.obdai.engine.model.GattServiceDescriptor(
                    serviceUuid = "FFF0",
                    characteristics = listOf(
                        com.frkqr.obdai.engine.model.GattCharacteristicDescriptor("FFF1", canWrite = true, canWriteWithoutResponse = false, canNotify = false, canIndicate = false),
                        com.frkqr.obdai.engine.model.GattCharacteristicDescriptor("FFF2", canWrite = false, canWriteWithoutResponse = false, canNotify = false, canIndicate = true)
                    )
                )
            )
        )!!
        assertEquals("OBD_FFF0_REVERSED_TX_FFF1_RX_FFF2", reversedFff0.profileName)
        assertFalse(reversedFff0.preferWriteWithoutResponse)

        val heuristicNoResp = ScannerProfiler.resolveUniversalBleObdPipe(
            listOf(
                com.frkqr.obdai.engine.model.GattServiceDescriptor(
                    serviceUuid = "FFF0",
                    characteristics = listOf(
                        com.frkqr.obdai.engine.model.GattCharacteristicDescriptor("FFF1", false, false, false, false)
                    )
                ),
                com.frkqr.obdai.engine.model.GattServiceDescriptor(
                    serviceUuid = "87654321-4321-8765-4321-abcdef012345",
                    characteristics = listOf(
                        com.frkqr.obdai.engine.model.GattCharacteristicDescriptor("87654321-4321-8765-4321-abcdef012346", canWrite = false, canWriteWithoutResponse = true, canNotify = true, canIndicate = false)
                    )
                )
            )
        )!!
        assertEquals("UNIVERSAL_HEURISTIC_GATT_UART", heuristicNoResp.profileName)
        assertTrue(heuristicNoResp.preferWriteWithoutResponse)

        // Live Handshake with STN, vLinker, and rejected ATH1
        val stnSim = DeterministicMultiEcuSimulator(stiIdentity = "STN2120 v5.0", vtiIdentity = null)
        stnSim.connect()
        val stnHand = ScannerHandshakeOrchestrator(ObdCommandSession(stnSim)).initializeAndFingerprint()
        assertEquals(com.frkqr.obdai.engine.model.ScannerChipsetFamily.STN1110_STN2120, stnHand.chipsetFamily)
        assertEquals("STN2120 V5.0", stnHand.firmwareIdRaw)

        val vlinkSim = DeterministicMultiEcuSimulator(stiIdentity = null, vtiIdentity = "VLINKER MC+ v2.2")
        vlinkSim.connect()
        vlinkSim.customOverrides["ATH1"] = "?\r>"
        val vlinkHand = ScannerHandshakeOrchestrator(ObdCommandSession(vlinkSim)).initializeAndFingerprint()
        assertEquals(com.frkqr.obdai.engine.model.ScannerChipsetFamily.MIC3322_VLINKER, vlinkHand.chipsetFamily)
        assertTrue(vlinkHand.useHeadersOn)

        val cloneNoAth1Sim = DeterministicMultiEcuSimulator(adapterIdentity = "ELM327 v2.1", rejectAts0AndAtal = true)
        cloneNoAth1Sim.connect()
        cloneNoAth1Sim.customOverrides["ATH1"] = "?\r>"
        val cloneNoAth1 = ScannerHandshakeOrchestrator(ObdCommandSession(cloneNoAth1Sim)).initializeAndFingerprint()
        assertFalse(cloneNoAth1.useHeadersOn)
        assertFalse(cloneNoAth1.useLongFrames)

        // SafeDtcClearCoordinator fallback RPM when 010C is NO DATA & raw un-headered "44" positive response
        cloneNoAth1Sim.customOverrides["010C"] = "NO DATA\r>"
        cloneNoAth1Sim.customOverrides["04"] = "44\r>"
        val cloneSession = ObdCommandSession(cloneNoAth1Sim)
        val cloneScanner = FullVehicleScanOrchestrator(cloneSession)
        val raw44Clear = SafeDtcClearCoordinator(cloneSession, cloneScanner).executeAuditedClear(
            preClearReport = emptyReport,
            ignitionKoeoVerified = true,
            userAcknowledgedReadinessReset = true,
            preClearSnapshotPersisted = true
        )
        assertTrue(raw44Clear.clearedSuccessfully)
        assertEquals("44", raw44Clear.ecuPositiveResponseRaw)

        cloneNoAth1Sim.customOverrides["0190"] = "SYNTAX ERROR\r>"
        val synResp = cloneSession.execute("0190")
        assertEquals(ObdResponseStatus.SYNTAX_ERROR, synResp.status)
        assertFalse(synResp.isPositive)

        cloneNoAth1Sim.customOverrides["0189"] = "BUS ERROR\r>"
        assertEquals(ObdResponseStatus.CAN_ERROR, cloneSession.execute("0189").status)
    }
}
