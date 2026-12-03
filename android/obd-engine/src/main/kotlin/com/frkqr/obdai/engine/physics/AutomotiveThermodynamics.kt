package com.frkqr.obdai.engine.physics

import com.frkqr.obdai.engine.model.EngineOperatingRegime
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
data class VolumetricEfficiencyInput(
    val mafGramsPerSec: Double,
    val mapKpa: Double,
    val intakeAirTempC: Double,
    val engineRpm: Double,
    val displacementLiters: Double
)

@Serializable
data class OperatingRegimeInput(
    val engineRpm: Double,
    val throttlePositionPct: Double,
    val coolantTempC: Double,
    val vehicleSpeedKmh: Double,
    val closedLoopActive: Boolean,
    val fuelCutDecelActive: Boolean = false
)

@Serializable
data class FuelTrimMatrixSample(
    val stftBank1Pct: Double,
    val ltftBank1Pct: Double,
    val stftBank2Pct: Double? = null,
    val ltftBank2Pct: Double? = null
)

@Serializable
data class FuelTrimDifferentialAnalysis(
    val idleTotalTrimB1Pct: Double,
    val load2500RpmTotalTrimB1Pct: Double,
    val idleToLoadDeltaPct: Double,
    val bank1ToBank2DeltaAtIdlePct: Double?
)

@Serializable
data class ChargingSystemSample(
    val engineRpm: Double,
    val pin16Voltage: Double,
    val pid42EcuModuleVoltage: Double?,
    val hasSmartAlternatorBms: Boolean,
    val sustainedSecondsBelowThreshold: Int
)

@Serializable
data class ChargingPhysicsMetrics(
    val harnessVoltageDropVolts: Double?,
    val chargingUnderLoadConfirmedFault: Boolean,
    val smartAlternatorNormalEconomyWindow: Boolean
)

@Serializable
data class ThermalSystemSample(
    val coolantTempC: Double,
    val coolantRiseRateDegPerMin: Double,
    val vehicleSpeedKmh: Double,
    val hasMappedThermostat: Boolean,
    val criticalEctThresholdC: Double = 110.0
)

@Serializable
data class ThermalPhysicsMetrics(
    val mappedThermostatNormalHighWindow: Boolean,
    val thermalRunawaySuspected: Boolean,
    val criticalOverheatConfirmed: Boolean
)

object AutomotiveThermodynamics {
    private const val DRY_AIR_SPECIFIC_GAS_CONSTANT_J_PER_KG_K = 287.058
    private const val KELVIN_OFFSET = 273.15

    fun computeVolumetricEfficiencyPct(input: VolumetricEfficiencyInput): Double {
        if (
            input.engineRpm <= 0.0 ||
            input.displacementLiters <= 0.0 ||
            input.mapKpa <= 0.0 ||
            input.mafGramsPerSec < 0.0
        ) {
            return 0.0
        }

        val tempKelvin = input.intakeAirTempC + KELVIN_OFFSET
        if (tempKelvin <= 150.0) {
            return 0.0
        }

        val cyclesPerSecond = input.engineRpm / 120.0
        val displacedVolumeM3PerSec = (input.displacementLiters * 0.001) * cyclesPerSecond
        val manifoldPressurePascals = input.mapKpa * 1000.0

        val theoreticalMassKgPerSec =
            (manifoldPressurePascals * displacedVolumeM3PerSec) /
                (DRY_AIR_SPECIFIC_GAS_CONSTANT_J_PER_KG_K * tempKelvin)

        val theoreticalMassGramsPerSec = theoreticalMassKgPerSec * 1000.0
        val vePct = (input.mafGramsPerSec / theoreticalMassGramsPerSec) * 100.0
        return round2(vePct)
    }

    fun classifyEngineOperatingRegime(sample: OperatingRegimeInput): EngineOperatingRegime {
        if (sample.engineRpm <= 0.0) {
            return EngineOperatingRegime.KOEO_SWITCH_ON
        }
        if (sample.engineRpm < 420.0) {
            return EngineOperatingRegime.CRANKING
        }
        if (
            sample.fuelCutDecelActive ||
            (!sample.closedLoopActive &&
                sample.throttlePositionPct <= 1.5 &&
                sample.engineRpm >= 1450.0 &&
                sample.vehicleSpeedKmh >= 25.0)
        ) {
            return EngineOperatingRegime.DFCO_COASTING
        }
        if (sample.throttlePositionPct >= 78.0 && !sample.closedLoopActive) {
            return EngineOperatingRegime.WOT_ENRICHMENT
        }
        if (!sample.closedLoopActive || sample.coolantTempC < 55.0) {
            return EngineOperatingRegime.COLD_OPEN_LOOP
        }
        if (sample.vehicleSpeedKmh <= 3.0 && sample.engineRpm <= 1050.0) {
            return EngineOperatingRegime.CLOSED_LOOP_IDLE
        }
        return EngineOperatingRegime.CLOSED_LOOP_CRUISE
    }

    fun computeFuelTrimDifferential(
        idleSample: FuelTrimMatrixSample,
        load2500RpmSample: FuelTrimMatrixSample
    ): FuelTrimDifferentialAnalysis {
        val idleTotalB1 = round2(idleSample.stftBank1Pct + idleSample.ltftBank1Pct)
        val loadTotalB1 = round2(load2500RpmSample.stftBank1Pct + load2500RpmSample.ltftBank1Pct)

        val bankDelta = if (idleSample.stftBank2Pct != null && idleSample.ltftBank2Pct != null) {
            val idleTotalB2 = idleSample.stftBank2Pct + idleSample.ltftBank2Pct
            round2(idleTotalB1 - idleTotalB2)
        } else {
            null
        }

        return FuelTrimDifferentialAnalysis(
            idleTotalTrimB1Pct = idleTotalB1,
            load2500RpmTotalTrimB1Pct = loadTotalB1,
            idleToLoadDeltaPct = round2(idleTotalB1 - loadTotalB1),
            bank1ToBank2DeltaAtIdlePct = bankDelta
        )
    }

    fun evaluateChargingSystemPhysics(sample: ChargingSystemSample): ChargingPhysicsMetrics {
        val drop = if (sample.pid42EcuModuleVoltage != null) {
            round2(abs(sample.pin16Voltage - sample.pid42EcuModuleVoltage))
        } else {
            null
        }

        val effectiveVoltage = sample.pid42EcuModuleVoltage ?: sample.pin16Voltage

        val smartBmsWindow =
            sample.engineRpm >= 650.0 &&
                sample.hasSmartAlternatorBms &&
                effectiveVoltage in 12.3..13.1

        val confirmedUndercharge =
            sample.engineRpm >= 800.0 &&
                effectiveVoltage < 12.1 &&
                sample.sustainedSecondsBelowThreshold >= 20

        return ChargingPhysicsMetrics(
            harnessVoltageDropVolts = drop,
            chargingUnderLoadConfirmedFault = confirmedUndercharge,
            smartAlternatorNormalEconomyWindow = smartBmsWindow
        )
    }

    fun evaluateThermalSystemPhysics(sample: ThermalSystemSample): ThermalPhysicsMetrics {
        val critical = sample.coolantTempC >= sample.criticalEctThresholdC
        val mappedNormal =
            !critical &&
                sample.hasMappedThermostat &&
                sample.coolantTempC in 98.0..106.5 &&
                sample.coolantRiseRateDegPerMin <= 2.5

        val runaway =
            !critical &&
                sample.coolantTempC >= 104.0 &&
                sample.coolantRiseRateDegPerMin >= 4.0 &&
                !mappedNormal

        return ThermalPhysicsMetrics(
            mappedThermostatNormalHighWindow = mappedNormal,
            thermalRunawaySuspected = runaway,
            criticalOverheatConfirmed = critical
        )
    }

    private fun round2(value: Double): Double = Math.round(value * 100.0) / 100.0
}
