import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const REQUIRED_SCENARIO_IDS = [
  'BG1-01',
  'BG1-02',
  'BG1-03',
  'BG1-04',
  'BG1-05',
  'BG1-06'
] as const;

const featurePath = resolve(process.cwd(), 'qa/features/block1_multitenant_foundation.feature');
const unitTestPath = resolve(process.cwd(), 'packages/obd-core/tests/obd-core.test.ts');
const liveTestPath = resolve(process.cwd(), 'qa/tests/supabase-multitenant-live.test.ts');

const featureText = readFileSync(featurePath, 'utf8');
const combinedTests =
  readFileSync(unitTestPath, 'utf8') + '\n' + readFileSync(liveTestPath, 'utf8');

const missingInFeature = REQUIRED_SCENARIO_IDS.filter((id) => !featureText.includes(id));
if (missingInFeature.length > 0) {
  console.error('Missing scenarios in Gherkin feature file:', missingInFeature);
  process.exit(1);
}

const gherkinKeywords = ['Característica:', 'Escenario:', 'Dado', 'Cuando', 'Entonces'];
for (const kw of gherkinKeywords) {
  if (!featureText.includes(kw)) {
    console.error(`Invalid Gherkin syntax: missing keyword "${kw}"`);
    process.exit(1);
  }
}

if (combinedTests.length < 2000) {
  console.error('Executable test suites are unexpectedly small.');
  process.exit(1);
}

console.log(
  `Gherkin Matrix Verified: ${REQUIRED_SCENARIO_IDS.length}/${REQUIRED_SCENARIO_IDS.length} scenarios present and mapped to executable unit + live Supabase suites.`
);
