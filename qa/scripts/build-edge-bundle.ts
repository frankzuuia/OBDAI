import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';

const ROOT = process.cwd();
const TARGET_ROOT = resolve(ROOT, 'supabase/functions/obdai-copilot/_shared');

const FILES_TO_SYNC: readonly [string, string][] = [
  ['packages/obd-core/src/vin-signature.ts', 'obd-core/vin-signature.ts'],
  ['packages/obd-core/src/obd-protocol-decoder.ts', 'obd-core/obd-protocol-decoder.ts'],
  ['packages/obd-core/src/thermodynamics.ts', 'obd-core/thermodynamics.ts'],
  ['packages/ai-orchestrator/src/obd-core-bridge.ts', 'ai-orchestrator/obd-core-bridge.ts'],
  ['packages/ai-orchestrator/src/llm-gateway.ts', 'ai-orchestrator/llm-gateway.ts'],
  ['packages/ai-orchestrator/src/search-and-vin.ts', 'ai-orchestrator/search-and-vin.ts'],
  ['packages/ai-orchestrator/src/copilot-catalog.ts', 'ai-orchestrator/copilot-catalog.ts'],
  ['packages/ai-orchestrator/src/copilot-tools.ts', 'ai-orchestrator/copilot-tools.ts'],
  ['packages/ai-orchestrator/src/orchestrator-loop.ts', 'ai-orchestrator/orchestrator-loop.ts']
];

const COMPACT_EDGE_ENUM_TYPES = `export interface PublicEnums {
  ignition_type: 'spark_gasoline' | 'compression_diesel' | 'hybrid' | 'electric';
  engine_operating_regime:
    | 'koeo_switch_on'
    | 'cranking'
    | 'cold_open_loop'
    | 'closed_loop_idle'
    | 'closed_loop_cruise'
    | 'wot_enrichment'
    | 'dfco_coasting';
  urgency_level: 'safe_monitor' | 'caution_service_soon' | 'high_limit_load' | 'critical_stop_now';
}

export type Enums<K extends keyof PublicEnums> = PublicEnums[K];
`;

function rewriteRelativeImportsForDeno(sourceText: string, relTarget: string): string {
  let updated = sourceText;
  if (relTarget.startsWith('ai-orchestrator/')) {
    updated = updated.replaceAll('../../obd-core/src/', '../obd-core/');
  }
  const lines = updated.split('\n').map((line) => {
    const trimmed = line.trim();
    if (
      (trimmed.startsWith('import ') ||
        trimmed.startsWith('export ') ||
        trimmed.startsWith('} from ')) &&
      trimmed.endsWith(".js';")
    ) {
      return line.slice(0, line.lastIndexOf(".js';")) + ".ts';";
    }
    return line;
  });
  return lines.join('\n');
}

for (const [srcRel, destRel] of FILES_TO_SYNC) {
  const srcAbs = resolve(ROOT, srcRel);
  const destAbs = resolve(TARGET_ROOT, destRel);
  mkdirSync(dirname(destAbs), { recursive: true });
  const raw = readFileSync(srcAbs, 'utf8');
  const denoReady = rewriteRelativeImportsForDeno(raw, destRel);
  writeFileSync(destAbs, denoReady, 'utf8');
}

const enumDest = resolve(TARGET_ROOT, 'obd-core/database.types.ts');
mkdirSync(dirname(enumDest), { recursive: true });
writeFileSync(enumDest, COMPACT_EDGE_ENUM_TYPES, 'utf8');

console.log(`Synced ${FILES_TO_SYNC.length + 1} shared modules into supabase/functions/obdai-copilot/_shared`);
