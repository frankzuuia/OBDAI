import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const REQUIRED_BLOCK1_IDS = ['BG1-01', 'BG1-02', 'BG1-03', 'BG1-04', 'BG1-05', 'BG1-06'] as const;
const REQUIRED_BLOCK2_IDS = ['BG2-01', 'BG2-02', 'BG2-03', 'BG2-04', 'BG2-05', 'BG2-06'] as const;

const f1 = readFileSync(
  resolve(process.cwd(), 'qa/features/block1_multitenant_foundation.feature'),
  'utf8'
);
const f2 = readFileSync(
  resolve(process.cwd(), 'qa/features/block2_ai_orchestrator_and_byok.feature'),
  'utf8'
);

for (const [label, content, ids] of [
  ['Block 1', f1, REQUIRED_BLOCK1_IDS],
  ['Block 2', f2, REQUIRED_BLOCK2_IDS]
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

console.log(
  `Gherkin Matrix Verified: ${REQUIRED_BLOCK1_IDS.length + REQUIRED_BLOCK2_IDS.length}/12 scenarios verified across Block 1 + Block 2.`
);
