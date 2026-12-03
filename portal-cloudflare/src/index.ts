export interface ObdAiPortalEnv {
  readonly APK_RELEASE_URL?: string;
  readonly APK_SHA256_HEX?: string;
  readonly APK_VERSION_CODE?: string;
  readonly APK_VERSION_NAME?: string;
}

export const OFFICIAL_CERT_SHA256_FINGERPRINT =
  '32:2B:98:28:9A:D4:2E:48:2E:29:DD:B7:BD:56:59:67:A2:90:57:CA:10:F4:E6:DC:0A:A7:FE:81:DB:FE:C8:D0';

export const DEFAULT_GITHUB_RELEASE_APK_URL =
  'https://github.com/frankzuuia/OBDAI/releases/download/v1.0.0/obdAI-v1.0.0-release.apk';

export const DEFAULT_APK_SHA256_HEX =
  '067bea7efdc9cdb256ee4df5a22611bd37f3f330ef5b6bc3fc49338b15afc3e0';

const SECURITY_HEADERS: Readonly<Record<string, string>> = {
  'Strict-Transport-Security': 'max-age=31536000; includeSubDomains',
  'X-Content-Type-Options': 'nosniff',
  'X-Frame-Options': 'DENY',
  'Referrer-Policy': 'strict-origin-when-cross-origin'
};

export function buildDigitalAssetLinksJson(): string {
  return JSON.stringify(
    [
      {
        relation: ['delegate_permission/common.handle_all_urls'],
        target: {
          namespace: 'android_app',
          package_name: 'com.frkqr.obdai',
          sha256_cert_fingerprints: [OFFICIAL_CERT_SHA256_FINGERPRINT]
        }
      }
    ],
    null,
    2
  );
}

export function buildOtaVersionManifest(env: ObdAiPortalEnv): Record<string, unknown> {
  const versionCode = Number.parseInt(env.APK_VERSION_CODE ?? '100', 10) || 100;
  const versionName = env.APK_VERSION_NAME ?? '1.0.0';
  const sha256Hex = env.APK_SHA256_HEX ?? DEFAULT_APK_SHA256_HEX;

  return {
    appId: 'com.frkqr.obdai',
    versionCode,
    versionName,
    apkDownloadUrl: 'https://obdai.frkqr.com/download/obdAI-v1.0.0-release.apk',
    directOriginUrl: env.APK_RELEASE_URL ?? DEFAULT_GITHUB_RELEASE_APK_URL,
    sha256Hex,
    certSha256Fingerprint: OFFICIAL_CERT_SHA256_FINGERPRINT,
    publishedAtIso: '2026-12-02T22:00:00Z',
    releaseNotesEs:
      'Versión 1.0.0 Producción: Escáner Universal OBD-II/UDS (SPP/BLE/Wi-Fi/USB-OTG), Códigos Divididos + Modal IA + Wizard 2 Fases (Táctil y Voz), Borrado Seguro Modo 04 KOEO y Copiloto con Pantalla Bloqueada.'
  };
}

function renderDarkOledPortalHtml(manifest: Record<string, unknown>): string {
  const versionName = String(manifest['versionName'] ?? '1.0.0');
  const sha256Hex = String(manifest['sha256Hex'] ?? '');
  return `<!DOCTYPE html>
<html lang="es">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>obdAI — Copiloto Automotriz Multi-Tenant (Descarga Directa APK)</title>
  <style>
    :root {
      --bg: #0B0F17;
      --card: #131A26;
      --border: #26334D;
      --cyan: #00E5FF;
      --emerald: #00E676;
      --amber: #FFB300;
      --text: #F3F6FA;
      --muted: #9AA8BC;
    }
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: var(--bg);
      color: var(--text);
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 24px;
    }
    .shell {
      max-width: 780px;
      width: 100%;
      background: var(--card);
      border: 1px solid var(--border);
      border-radius: 20px;
      padding: 32px;
      box-shadow: 0 20px 60px rgba(0,0,0,0.65);
    }
    .badge {
      display: inline-block;
      padding: 6px 12px;
      border-radius: 999px;
      background: rgba(0, 229, 255, 0.12);
      border: 1px solid var(--cyan);
      color: var(--cyan);
      font-size: 13px;
      font-weight: 700;
      letter-spacing: 0.4px;
    }
    h1 { font-size: 32px; margin-top: 14px; letter-spacing: -0.5px; }
    p.lead { color: var(--muted); margin-top: 10px; line-height: 1.6; font-size: 16px; }
    .cta-box {
      margin-top: 24px;
      padding: 22px;
      border-radius: 16px;
      background: #172030;
      border: 1px solid var(--emerald);
      display: flex;
      flex-wrap: wrap;
      gap: 20px;
      align-items: center;
      justify-content: space-between;
    }
    .btn-download {
      display: inline-block;
      background: var(--emerald);
      color: #002611;
      font-weight: 800;
      font-size: 17px;
      text-decoration: none;
      padding: 15px 26px;
      border-radius: 12px;
    }
    .meta {
      margin-top: 18px;
      font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
      font-size: 12px;
      color: var(--muted);
      word-break: break-all;
      line-height: 1.7;
    }
    .features {
      margin-top: 22px;
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
      gap: 12px;
    }
    .feat {
      padding: 14px;
      border-radius: 12px;
      border: 1px solid var(--border);
      background: rgba(255,255,255,0.02);
      font-size: 14px;
      line-height: 1.45;
    }
    .feat strong { color: var(--cyan); display: block; margin-bottom: 4px; }
  </style>
</head>
<body>
  <main class="shell">
    <span class="badge">APK DIRECTA OFICIAL • v${versionName}</span>
    <h1>obdAI — Copiloto Mecánico Cuántico</h1>
    <p class="lead">
      Diagnóstico automotriz Multi-Tenant (Conductores, Talleres y Flotillas) compatible con cualquier escáner OBD-II / UDS (Bluetooth Clásico SPP, BLE Universal, Wi-Fi 35000 y USB-OTG), voz manos libres con pantalla bloqueada y guía de reparación paso a paso.
    </p>

    <section class="cta-box">
      <div>
        <div style="font-weight:700;font-size:18px;margin-bottom:6px;">Instalación Directa Android (8.0 a 15)</div>
        <div style="color:var(--muted);font-size:14px;">Firmada criptográficamente (RSA-4096 V2/V3) • Sin bloqueos de tienda</div>
      </div>
      <a class="btn-download" href="/download/obdAI-v1.0.0-release.apk">Descargar obdAI v${versionName} (.APK)</a>
    </section>

    <div class="features">
      <div class="feat"><strong>Escáner Universal + Anti-Clones</strong>Conecta ELM327 v1.4/v1.5/v2.1, STN, OBDLink, Veepeak y vLinker sin errores.</div>
      <div class="feat"><strong>Códigos Divididos + Wizard 2 Fases</strong>Modal en español claro y pasos táctiles o por voz para diagnosticar antes de gastar.</div>
      <div class="feat"><strong>Borrado Seguro Modo 04 (KOEO)</strong>Candado físico RPM=0, respaldo forense previo y re-escaneo automático.</div>
    </div>

    <div class="meta">
      <div><strong>Package ID:</strong> com.frkqr.obdai</div>
      <div><strong>APK SHA-256:</strong> ${sha256Hex}</div>
      <div><strong>Cert SHA-256:</strong> ${OFFICIAL_CERT_SHA256_FINGERPRINT}</div>
    </div>
  </main>
</body>
</html>`;
}

export default {
  async fetch(request: Request, env: ObdAiPortalEnv): Promise<Response> {
    const url = new URL(request.url);
    const path = url.pathname;

    console.log(
      JSON.stringify({
        service: 'obdai-frkqr-portal',
        method: request.method,
        path
      })
    );

    if (path === '/.well-known/assetlinks.json') {
      return new Response(buildDigitalAssetLinksJson(), {
        status: 200,
        headers: {
          ...SECURITY_HEADERS,
          'Content-Type': 'application/json; charset=utf-8',
          'Cache-Control': 'public, max-age=3600'
        }
      });
    }

    if (path === '/version.json') {
      const manifest = buildOtaVersionManifest(env);
      return new Response(JSON.stringify(manifest, null, 2), {
        status: 200,
        headers: {
          ...SECURITY_HEADERS,
          'Content-Type': 'application/json; charset=utf-8',
          'Cache-Control': 'no-store'
        }
      });
    }

    if (path === '/download' || path.startsWith('/download/')) {
      const targetUrl = env.APK_RELEASE_URL ?? DEFAULT_GITHUB_RELEASE_APK_URL;
      return new Response(null, {
        status: 302,
        headers: {
          ...SECURITY_HEADERS,
          Location: targetUrl,
          'Cache-Control': 'no-store'
        }
      });
    }

    if (path === '/healthz') {
      return new Response(JSON.stringify({ status: 'ok', domain: 'obdai.frkqr.com' }), {
        status: 200,
        headers: {
          ...SECURITY_HEADERS,
          'Content-Type': 'application/json; charset=utf-8'
        }
      });
    }

    const manifest = buildOtaVersionManifest(env);
    return new Response(renderDarkOledPortalHtml(manifest), {
      status: 200,
      headers: {
        ...SECURITY_HEADERS,
        'Content-Type': 'text/html; charset=utf-8'
      }
    });
  }
};
