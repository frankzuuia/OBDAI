import { existsSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { createClient } from '@supabase/supabase-js';
import { beforeAll, describe, expect, it } from 'vitest';
import type { Database } from '../../packages/obd-core/src/database.types.js';

function loadDotEnv(): void {
  const envPath = resolve(process.cwd(), '.env');
  if (!existsSync(envPath)) return;
  for (const line of readFileSync(envPath, 'utf8').split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const eq = trimmed.indexOf('=');
    if (eq > 0) {
      const k = trimmed.slice(0, eq).trim();
      const v = trimmed.slice(eq + 1).trim();
      if (!process.env[k]) process.env[k] = v;
    }
  }
}

loadDotEnv();

const SUPABASE_URL = process.env['SUPABASE_URL'] ?? '';
const SUPABASE_ANON_KEY = process.env['SUPABASE_ANON_KEY'] ?? '';
const QA_PASSWORD = process.env['OBDAI_QA_PASSWORD'] ?? '';
const EDGE_URL = `${SUPABASE_URL}/functions/v1/obdai-copilot`;

describe('Live Deployed Supabase Edge Function obdai-copilot & NHTSA vPIC E2E (BG2-06)', () => {
  let alfaJwt = '';
  let betaJwt = '';
  let alfaTenantId = '';

  beforeAll(async () => {
    const alfaClient = createClient<Database>(SUPABASE_URL, SUPABASE_ANON_KEY, {
      auth: { persistSession: false, autoRefreshToken: false }
    });
    const betaClient = createClient<Database>(SUPABASE_URL, SUPABASE_ANON_KEY, {
      auth: { persistSession: false, autoRefreshToken: false }
    });

    const [alfaSign, betaSign] = await Promise.all([
      alfaClient.auth.signInWithPassword({
        email: 'qa-owner-alfa@obdai.internal',
        password: QA_PASSWORD
      }),
      betaClient.auth.signInWithPassword({
        email: 'qa-owner-beta@obdai.internal',
        password: QA_PASSWORD
      })
    ]);

    expect(alfaSign.error).toBeNull();
    expect(betaSign.error).toBeNull();

    alfaJwt = alfaSign.data.session!.access_token;
    betaJwt = betaSign.data.session!.access_token;

    const { data: alfaProfile } = await alfaClient
      .from('profiles')
      .select('default_tenant_id')
      .eq('id', alfaSign.data.user!.id)
      .single();
    alfaTenantId = alfaProfile!.default_tenant_id!;
  });

  it('rejects unauthenticated requests with 401 and blocks cross-tenant impersonation with 403', async () => {
    const noAuthResp = await fetch(EDGE_URL, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ tenantId: alfaTenantId, mode: 'decode_vin_direct', vin: '1HGCM82633A004352' })
    });
    expect(noAuthResp.status).toBe(401);

    // Rival Taller Beta attempts calling Edge Function passing Taller Alfa's tenantId
    const crossTenantResp = await fetch(EDGE_URL, {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        apikey: SUPABASE_ANON_KEY,
        Authorization: `Bearer ${betaJwt}`
      },
      body: JSON.stringify({ tenantId: alfaTenantId, mode: 'decode_vin_direct', vin: '1HGCM82633A004352' })
    });
    expect(crossTenantResp.status).toBe(403);
    const crossBody = (await crossTenantResp.json()) as { error?: string };
    expect(crossBody.error).toBe('TENANT_ACCESS_DENIED');
  });

  it('decodes a real VIN live via NHTSA vPIC inside Supabase Edge Runtime and serves subsequent calls from powertrain_catalog cache', async () => {
    const resp1 = await fetch(EDGE_URL, {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        apikey: SUPABASE_ANON_KEY,
        Authorization: `Bearer ${alfaJwt}`
      },
      body: JSON.stringify({
        tenantId: alfaTenantId,
        mode: 'decode_vin_direct',
        vin: '1HGCM82633A004352'
      })
    });

    expect(resp1.status).toBe(200);
    const body1 = (await resp1.json()) as {
      status: string;
      dossier: {
        make: string;
        model: string;
        modelYear: number;
        wmiVdsDescriptor: string;
        fromCatalogCache: boolean;
      };
    };
    expect(body1.status).toBe('ok');
    expect(body1.dossier.make.toUpperCase()).toBe('HONDA');
    expect(body1.dossier.modelYear).toBe(2003);
    expect(body1.dossier.wmiVdsDescriptor).toBe('1HGCM826_3');

    // Second call with a DIFFERENT serial number of the same 2003 Honda Accord hits shared catalog cache!
    const resp2 = await fetch(EDGE_URL, {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        apikey: SUPABASE_ANON_KEY,
        Authorization: `Bearer ${alfaJwt}`
      },
      body: JSON.stringify({
        tenantId: alfaTenantId,
        mode: 'decode_vin_direct',
        vin: '1HGCM82633A888888'
      })
    });
    expect(resp2.status).toBe(200);
    const body2 = (await resp2.json()) as typeof body1;
    expect(body2.dossier.fromCatalogCache).toBe(true);
    expect(body2.dossier.make.toUpperCase()).toBe('HONDA');
  });

  it('returns clean 422 BYOK_CREDENTIAL_NOT_FOUND when tenant has not configured an AI key yet', async () => {
    const resp = await fetch(EDGE_URL, {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        apikey: SUPABASE_ANON_KEY,
        Authorization: `Bearer ${alfaJwt}`
      },
      body: JSON.stringify({
        tenantId: alfaTenantId,
        provider: 'qwen',
        userPrompt: 'Dame el resumen del viaje'
      })
    });
    expect(resp.status).toBe(422);
    const body = (await resp.json()) as { error?: string };
    expect(body.error).toBe('BYOK_CREDENTIAL_NOT_FOUND:qwen');
  });
});
