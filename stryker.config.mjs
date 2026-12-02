/** @type {import('@stryker-mutator/api/core').PartialStrykerOptions} */
export default {
  packageManager: 'npm',
  testRunner: 'vitest',
  checkers: ['typescript'],
  tsconfigFile: 'tsconfig.json',
  ignoreStatic: true,
  ignorePatterns: ['supabase/functions/**'],
  mutate: [
    'packages/obd-core/src/vin-signature.ts',
    'packages/obd-core/src/obd-protocol-decoder.ts',
    'packages/obd-core/src/scanner-fingerprint.ts',
    'packages/obd-core/src/thermodynamics.ts',
    'packages/ai-orchestrator/src/llm-gateway.ts',
    'packages/ai-orchestrator/src/search-and-vin.ts',
    'packages/ai-orchestrator/src/copilot-tools.ts',
    'packages/ai-orchestrator/src/orchestrator-loop.ts'
  ],
  vitest: {
    configFile: 'vitest.config.ts',
    related: true
  },
  reporters: ['clear-text', 'progress', 'json'],
  jsonReporter: {
    fileName: 'qa/reports/mutation-report.json'
  },
  thresholds: {
    high: 90,
    low: 85,
    break: 85
  }
};
