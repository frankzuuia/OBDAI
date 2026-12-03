import { execFileSync } from 'node:child_process';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

const cfScript = resolve(process.cwd(), 'qa/scripts/deploy-cloudflare-obdai-only.ps1');
const fbScript = resolve(process.cwd(), 'qa/scripts/provision-firebase-obdai-isolated.ps1');

describe('BG6-04 Sacred Production Infrastructure Isolation Guardrails', () => {
  it('blocks any Cloudflare hostname other than obdai.frkqr.com and allows obdai.frkqr.com DryRun', () => {
    expect(() =>
      execFileSync(
        'powershell',
        ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', cfScript, '-TargetHostname', 'app.frkqr.com', '-DryRunOnly'],
        { encoding: 'utf8', stdio: 'pipe' }
      )
    ).toThrow(/SECURITY_ISOLATION_BREACH_BLOCKED/);

    const okOut = execFileSync(
      'powershell',
      ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', cfScript, '-TargetHostname', 'obdai.frkqr.com', '-DryRunOnly'],
      { encoding: 'utf8' }
    );
    expect(okOut).toContain('Target strictly locked to obdai.frkqr.com');
  });

  it('blocks touching rutas-five-prod-2026 and ana-rutas-five-dev-2026 and verifies figodidi@gmail.com', () => {
    for (const forbidden of ['rutas-five-prod-2026', 'ana-rutas-five-dev-2026', 'other-prod-123']) {
      expect(() =>
        execFileSync(
          'powershell',
          ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', fbScript, '-NewProjectId', forbidden, '-DryRunOnly'],
          { encoding: 'utf8', stdio: 'pipe' }
        )
      ).toThrow(/SECURITY_ISOLATION_BREACH_BLOCKED/);
    }

    const okFb = execFileSync(
      'powershell',
      ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', fbScript, '-NewProjectId', 'obdai-frkqr-2026', '-DryRunOnly'],
      { encoding: 'utf8' }
    );
    expect(okFb).toContain('Active account=figodidi@gmail.com');
    expect(okFb).toContain('isolated project=obdai-frkqr-2026');
  });
});
