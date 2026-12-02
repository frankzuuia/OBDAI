export {
  classifyEngineOperatingRegime,
  computeFuelTrimDifferential,
  computeVolumetricEfficiencyPct,
  evaluateChargingSystemPhysics
} from '../obd-core/thermodynamics.ts';

export {
  evaluateUsedCarAuditVector,
  validateMode04ClearSafetyGate
} from '../obd-core/obd-protocol-decoder.ts';

import type { Enums } from '../obd-core/database.types.ts';
export type UrgencyLevelLiteral = Enums<'urgency_level'>;
