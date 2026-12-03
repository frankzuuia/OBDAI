import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const REQUIRED_BLOCK1_IDS = ['BG1-01', 'BG1-02', 'BG1-03', 'BG1-04', 'BG1-05', 'BG1-06'] as const;
const REQUIRED_BLOCK2_IDS = ['BG2-01', 'BG2-02', 'BG2-03', 'BG2-04', 'BG2-05', 'BG2-06'] as const;
const REQUIRED_BLOCK3_IDS = ['BG3-01', 'BG3-02', 'BG3-03', 'BG3-04', 'BG3-05', 'BG3-06'] as const;
const REQUIRED_BLOCK4_IDS = ['BG4-01', 'BG4-02', 'BG4-03', 'BG4-04', 'BG4-05', 'BG4-06'] as const;
const REQUIRED_BLOCK5_IDS = ['BG5-01', 'BG5-02', 'BG5-03', 'BG5-04', 'BG5-05', 'BG5-06'] as const;
const REQUIRED_BLOCK6_IDS = ['BG6-01', 'BG6-02', 'BG6-03', 'BG6-04', 'BG6-05', 'BG6-06'] as const;

const files = [
  ['Block 1', 'qa/features/block1_multitenant_foundation.feature', REQUIRED_BLOCK1_IDS],
  ['Block 2', 'qa/features/block2_ai_orchestrator_and_byok.feature', REQUIRED_BLOCK2_IDS],
  ['Block 3', 'qa/features/block3_android_obd_engine.feature', REQUIRED_BLOCK3_IDS],
  ['Block 4', 'qa/features/block4_screen_locked_voice_copilot.feature', REQUIRED_BLOCK4_IDS],
  ['Block 5', 'qa/features/block5_dark_oled_cockpit_ui.feature', REQUIRED_BLOCK5_IDS],
  ['Block 6', 'qa/features/block6_production_release_and_ota.feature', REQUIRED_BLOCK6_IDS]
] as const;

let total = 0;
for (const [label, relPath, ids] of files) {
  const content = readFileSync(resolve(process.cwd(), relPath), 'utf8');
  const missing = ids.filter((id) => !content.includes(id));
  if (missing.length > 0) {
    console.error(`Missing scenarios in ${label}:`, missing);
    process.exit(1);
  }
  for (const kw of ['Característica:', 'Escenario:', 'Dado', 'Cuando', 'Entonces']) {
    if (!content.includes(kw)) {
      console.error(`Missing Gherkin keyword "${kw}" in ${label}`);
      process.exit(1);
    }
  }
  total += ids.length;
}

console.log(
  `Gherkin Matrix Verified: ${total}/${total} scenarios verified across Blocks 1..6.`
);
