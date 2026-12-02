import type { Enums } from './database.types.js';

export type EngineOperatingRegime = Enums<'engine_operating_regime'>;

const DRY_AIR_SPECIFIC_GAS_CONSTANT_J_PER_KG_K = 287.058;
const KELVIN_OFFSET = 273.15;

export interface VolumetricEfficiencyInput {
  readonly mafGramsPerSec: number;
  readonly mapKpa: number;
  readonly intakeAirTempC: number;
  readonly engineRpm: number;
  readonly displacementLiters: number;
}

export interface OperatingRegimeInput {
  readonly engineRpm: number;
  readonly throttlePositionPct: number;
  readonly coolantTempC: number;
  readonly vehicleSpeedKmh: number;
  readonly closedLoopActive: boolean;
  readonly fuelCutDecelActive?: boolean;
}

export interface FuelTrimMatrixSample {
  readonly stftBank1Pct: number;
  readonly ltftBank1Pct: number;
  readonly stftBank2Pct?: number | null;
  readonly ltftBank2Pct?: number | null;
}

export interface FuelTrimDifferentialAnalysis {
  readonly idleTotalTrimB1Pct: number;
  readonly load2500RpmTotalTrimB1Pct: number;
  readonly idleToLoadDeltaPct: number;
  readonly bank1ToBank2DeltaAtIdlePct: number | null;
}

export interface ChargingSystemSample {
  readonly engineRpm: number;
  readonly pin16Voltage: number;
  readonly pid42EcuModuleVoltage: number | null;
  readonly hasSmartAlternatorBms: boolean;
  readonly sustainedSecondsBelowThreshold: number;
}

export interface ChargingPhysicsMetrics {
  readonly harnessVoltageDropVolts: number | null;
  readonly chargingUnderLoadConfirmedFault: boolean;
  readonly smartAlternatorNormalEconomyWindow: boolean;
}

/**
 * Calculates real-time thermodynamic Volumetric Efficiency (VE%) via the Ideal Gas Law:
 * m_dot_theoretical (g/s) = (P_Pa * V_dot_m3_per_s) / (R_specific * T_Kelvin) * 1000
 */
export function computeVolumetricEfficiencyPct(input: VolumetricEfficiencyInput): number {
  if (
    input.engineRpm <= 0 ||
    input.displacementLiters <= 0 ||
    input.mapKpa <= 0 ||
    input.mafGramsPerSec < 0
  ) {
    return 0;
  }

  const tempKelvin = input.intakeAirTempC + KELVIN_OFFSET;
  if (tempKelvin <= 150) {
    return 0;
  }

  const cyclesPerSecond = input.engineRpm / 120.0;
  const displacedVolumeM3PerSec = (input.displacementLiters * 0.001) * cyclesPerSecond;
  const manifoldPressurePascals = input.mapKpa * 1000.0;

  const theoreticalMassKgPerSec =
    (manifoldPressurePascals * displacedVolumeM3PerSec) /
    (DRY_AIR_SPECIFIC_GAS_CONSTANT_J_PER_KG_K * tempKelvin);

  const theoreticalMassGramsPerSec = theoreticalMassKgPerSec * 1000.0;
  const vePct = (input.mafGramsPerSec / theoreticalMassGramsPerSec) * 100.0;
  return Math.round(vePct * 100) / 100;
}

export function classifyEngineOperatingRegime(
  sample: OperatingRegimeInput
): EngineOperatingRegime {
  if (sample.engineRpm <= 0) {
    return 'koeo_switch_on';
  }
  if (sample.engineRpm < 420) {
    return 'cranking';
  }
  if (
    sample.fuelCutDecelActive === true ||
    (!sample.closedLoopActive &&
      sample.throttlePositionPct <= 1.5 &&
      sample.engineRpm >= 1450 &&
      sample.vehicleSpeedKmh >= 25)
  ) {
    return 'dfco_coasting';
  }
  if (sample.throttlePositionPct >= 78 && !sample.closedLoopActive) {
    return 'wot_enrichment';
  }
  if (!sample.closedLoopActive || sample.coolantTempC < 55) {
    return 'cold_open_loop';
  }
  if (sample.vehicleSpeedKmh <= 3 && sample.engineRpm <= 1050) {
    return 'closed_loop_idle';
  }
  return 'closed_loop_cruise';
}

export function computeFuelTrimDifferential(
  idleSample: FuelTrimMatrixSample,
  load2500RpmSample: FuelTrimMatrixSample
): FuelTrimDifferentialAnalysis {
  const idleTotalB1 =
    Math.round((idleSample.stftBank1Pct + idleSample.ltftBank1Pct) * 100) / 100;
  const loadTotalB1 =
    Math.round((load2500RpmSample.stftBank1Pct + load2500RpmSample.ltftBank1Pct) * 100) / 100;

  let bankDelta: number | null = null;
  if (
    typeof idleSample.stftBank2Pct === 'number' &&
    typeof idleSample.ltftBank2Pct === 'number'
  ) {
    const idleTotalB2 = idleSample.stftBank2Pct + idleSample.ltftBank2Pct;
    bankDelta = Math.round((idleTotalB1 - idleTotalB2) * 100) / 100;
  }

  return {
    idleTotalTrimB1Pct: idleTotalB1,
    load2500RpmTotalTrimB1Pct: loadTotalB1,
    idleToLoadDeltaPct: Math.round((idleTotalB1 - loadTotalB1) * 100) / 100,
    bank1ToBank2DeltaAtIdlePct: bankDelta
  };
}

export function evaluateChargingSystemPhysics(
  sample: ChargingSystemSample
): ChargingPhysicsMetrics {
  const drop =
    typeof sample.pid42EcuModuleVoltage === 'number'
      ? Math.round(Math.abs(sample.pin16Voltage - sample.pid42EcuModuleVoltage) * 100) / 100
      : null;

  const effectiveVoltage = sample.pid42EcuModuleVoltage ?? sample.pin16Voltage;

  const smartBmsWindow =
    sample.engineRpm >= 650 &&
    sample.hasSmartAlternatorBms &&
    effectiveVoltage >= 12.3 &&
    effectiveVoltage <= 13.1;

  const confirmedUndercharge =
    sample.engineRpm >= 800 &&
    effectiveVoltage < 12.1 &&
    sample.sustainedSecondsBelowThreshold >= 20;

  return {
    harnessVoltageDropVolts: drop,
    chargingUnderLoadConfirmedFault: confirmedUndercharge,
    smartAlternatorNormalEconomyWindow: smartBmsWindow
  };
}
