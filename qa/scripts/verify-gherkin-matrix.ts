import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const REQUIRED_BLOCK1_IDS = ['BG1-01', 'BG1-02', 'BG1-03', 'BG1-04', 'BG1-05', 'BG1-06'] as const;
const REQUIRED_BLOCK2_IDS = ['BG2-01', 'BG2-02', 'BG2-03', 'BG2-04', 'BG2-05', 'BG2-06'] as const;
const REQUIRED_BLOCK3_IDS = ['BG3-01', 'BG3-02', 'BG3-03', 'BG3-04', 'BG3-05', 'BG3-06'] as const;
const REQUIRED_BLOCK4_IDS = ['BG4-01', 'BG4-02', 'BG4-03', 'BG4-04', 'BG4-05', 'BG4-06'] as const;
const REQUIRED_BLOCK5_IDS = ['BG5-01', 'BG5-02', 'BG5-03', 'BG5-04', 'BG5-05', 'BG5-06'] as const;

const f1 = readFileSync(
  resolve(process.cwd(), 'qa/features/block1_multitenant_foundation.feature'),
  'utf8'
);
const f2 = readFileSync(
  resolve(process.cwd(), 'qa/features/block2_ai_orchestrator_and_byok.feature'),
  'utf8'
);
const f3 = readFileSync(
  resolve(process.cwd(), 'qa/features/block3_android_obd_engine.feature'),
  'utf8'
);
const f4 = readFileSync(
  resolve(process.cwd(), 'qa/features/block4_screen_locked_voice_copilot.feature'),
  'utf8'
);
const f5 = readFileSync(
  resolve(process.cwd(), 'qa/features/block5_dark_oled_cockpit_ui.feature'),
  'utf8'
);

for (const [label, content, ids] of [
  ['Block 1', f1, REQUIRED_BLOCK1_IDS],
  ['Block 2', f2, REQUIRED_BLOCK2_IDS],
  ['Block 3', f3, REQUIRED_BLOCK3_IDS],
  ['Block 4', f4, REQUIRED_BLOCK4_IDS],
  ['Block 5', f5, REQUIRED_BLOCK5_IDS]
] as const) {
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
}

const total =
  REQUIRED_BLOCK1_IDS.length +
  REQUIRED_BLOCK2_IDS.length +
  REQUIRED_BLOCK3_IDS.length +
  REQUIRED_BLOCK4_IDS.length +
  REQUIRED_BLOCK5_IDS.length;
console.log(
  `Gherkin Matrix Verified: ${total}/${total} scenarios verified across Blocks 1..5.`
);
