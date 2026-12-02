export {
  classifyEngineOperatingRegime,
  computeFuelTrimDifferential,
  computeVolumetricEfficiencyPct,
  evaluateChargingSystemPhysics
} from '../../obd-core/src/thermodynamics.js';

export {
  evaluateUsedCarAuditVector,
  validateMode04ClearSafetyGate
} from '../../obd-core/src/obd-protocol-decoder.js';

import type { Enums } from '../../obd-core/src/database.types.js';
export type UrgencyLevelLiteral = Enums<'urgency_level'>;
