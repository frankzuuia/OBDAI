import { describe, expect, it } from 'vitest';
import worker, {
  OFFICIAL_CERT_SHA256_FINGERPRINT
} from '../src/index.js';

describe('obdai.frkqr.com Isolated Cloudflare Portal Worker', () => {
  it('serves verified Android App Links assetlinks.json for com.frkqr.obdai', async () => {
    const res = await worker.fetch(
      new Request('https://obdai.frkqr.com/.well-known/assetlinks.json'),
      {}
    );
    expect(res.status).toBe(200);
    const json = (await res.json()) as Array<{
      target: { package_name: string; sha256_cert_fingerprints: string[] };
    }>;
    expect(json[0]?.target.package_name).toBe('com.frkqr.obdai');
    expect(json[0]?.target.sha256_cert_fingerprints).toContain(
      OFFICIAL_CERT_SHA256_FINGERPRINT
    );
  });

  it('serves OTA version.json manifest and redirects /download to signed Release APK', async () => {
    const verRes = await worker.fetch(
      new Request('https://obdai.frkqr.com/version.json'),
      { APK_SHA256_HEX: 'abc123sha256' }
    );
    expect(verRes.status).toBe(200);
    const manifest = (await verRes.json()) as Record<string, unknown>;
    expect(manifest['appId']).toBe('com.frkqr.obdai');
    expect(manifest['versionCode']).toBe(111);
    expect(manifest['sha256Hex']).toBe('abc123sha256');

    const dlRes = await worker.fetch(
      new Request('https://obdai.frkqr.com/download/obdAI-v1.1.1-release.apk'),
      {}
    );
    expect(dlRes.status).toBe(302);
    expect(dlRes.headers.get('Location')).toContain('obdAI-v1.1.1-release.apk');
  });

  it('renders Dark-OLED HTML landing page with SHA-256 metadata on /', async () => {
    const htmlRes = await worker.fetch(new Request('https://obdai.frkqr.com/'), {
      APK_SHA256_HEX: 'deadbeef999'
    });
    expect(htmlRes.status).toBe(200);
    const html = await htmlRes.text();
    expect(html).toContain('obdAI — Copiloto Mecánico Cuántico');
    expect(html).toContain('deadbeef999');
  });

  it('serves /auth/confirmed Glassmorphism confirmation page redirecting to com.frkqr.obdai://auth-callback', async () => {
    const res = await worker.fetch(
      new Request('https://obdai.frkqr.com/auth/confirmed'),
      {}
    );
    expect(res.status).toBe(200);
    expect(res.headers.get('Content-Type')).toContain('text/html');
    const html = await res.text();
    expect(html).toContain('¡Cuenta verificada en obdAI!');
    expect(html).toContain('com.frkqr.obdai://auth-callback');
  });
});
