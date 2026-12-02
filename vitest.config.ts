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
        'packages/obd-core/src/thermodynamics.ts'
      ],
      reporter: ['text', 'json-summary'],
      thresholds: {
        lines: 95,
        functions: 95,
        statements: 95,
        branches: 90
      }
    }
  }
});
