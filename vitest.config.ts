import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: {
    environment: 'node',
    testTimeout: 30000,
    coverage: {
      provider: 'v8',
      include: [
        'packages/obd-core/src/vin-signature.ts',
        'packages/obd-core/src/obd-protocol-decoder.ts',
        'packages/obd-core/src/scanner-fingerprint.ts',
        'packages/obd-core/src/thermodynamics.ts',
        'packages/ai-orchestrator/src/llm-gateway.ts',
        'packages/ai-orchestrator/src/search-and-vin.ts',
        'packages/ai-orchestrator/src/copilot-tools.ts',
        'packages/ai-orchestrator/src/orchestrator-loop.ts'
      ],
      reporter: ['text', 'json-summary'],
      thresholds: {
        lines: 94,
        functions: 95,
        statements: 94,
        branches: 88
      }
    }
  }
});
