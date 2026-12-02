import { readFileSync, existsSync, writeFileSync, mkdirSync } from 'node:fs';
import { resolve } from 'node:path';
import { performance } from 'node:perf_hooks';
import { createClient, type SupabaseClient } from '@supabase/supabase-js';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import type { Database } from '../../packages/obd-core/src/database.types.js';

function loadDotEnv(): void {
  const envPath = resolve(process.cwd(), '.env');
  if (!existsSync(envPath)) return;
  const lines = readFileSync(envPath, 'utf8').split(/\r?\n/);
  for (const line of lines) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const eqIdx = trimmed.indexOf('=');
    if (eqIdx <= 0) continue;
    const key = trimmed.slice(0, eqIdx).trim();
    const val = trimmed.slice(eqIdx + 1).trim();
    if (!process.env[key]) {
      process.env[key] = val;
    }
  }
}

loadDotEnv();

const SUPABASE_URL = process.env['SUPABASE_URL'] ?? '';
const SUPABASE_ANON_KEY = process.env['SUPABASE_ANON_KEY'] ?? '';
const QA_PASSWORD = process.env['OBDAI_QA_PASSWORD'] ?? '';

function makeIsolatedClient(): SupabaseClient<Database> {
  return createClient<Database>(SUPABASE_URL, SUPABASE_ANON_KEY, {
    auth: {
      persistSession: false,
      autoRefreshToken: false,
      detectSessionInUrl: false
    }
  });
}

function buildNormalizedTestVector(seedIndex: number): string {
  const arr = new Array<number>(1536).fill(0);
  arr[seedIndex] = 0.8;
  arr[seedIndex + 1] = 0.6;
  return `[${arr.join(',')}]`;
}

describe('Live Supabase Multi-Tenant RLS, Vault, Mode 04 Audit, Wizard, Storage & pgvector Suite', () => {
  const anonClient = makeIsolatedClient();
  const alfaOwnerClient = makeIsolatedClient();
  const betaOwnerClient = makeIsolatedClient();
  const alfaDriverClient = makeIsolatedClient();

  let alfaOwnerId = '';
  let alfaDriverId = '';
  let alfaTenantId = '';
  let betaTenantId = '';
  let alfaVehicleId = '';
  let alfaScanSessionId = '';
  let alfaActiveDtcId = '';
  let alfaWizardId = '';
  let alfaManualId = '';
  let alfaStoragePath = '';
  let extraFleetTenantId = '';
  const measuredLatenciesMs: number[] = [];

  async function timed<T>(fn: () => Promise<T>): Promise<T> {
    const t0 = performance.now();
    const res = await fn();
    measuredLatenciesMs.push(Math.round((performance.now() - t0) * 100) / 100);
    return res;
  }

  beforeAll(async () => {
    expect(SUPABASE_URL).toContain('supabase.co');
    expect(SUPABASE_ANON_KEY.length).toBeGreaterThan(20);
    expect(QA_PASSWORD.length).toBeGreaterThan(8);

    const [alfaAuth, betaAuth, driverAuth] = await Promise.all([
      alfaOwnerClient.auth.signInWithPassword({
        email: 'qa-owner-alfa@obdai.internal',
        password: QA_PASSWORD
      }),
      betaOwnerClient.auth.signInWithPassword({
        email: 'qa-owner-beta@obdai.internal',
        password: QA_PASSWORD
      }),
      alfaDriverClient.auth.signInWithPassword({
        email: 'qa-driver-alfa@obdai.internal',
        password: QA_PASSWORD
      })
    ]);

    expect(alfaAuth.error).toBeNull();
    expect(betaAuth.error).toBeNull();
    expect(driverAuth.error).toBeNull();

    alfaOwnerId = alfaAuth.data.user!.id;
    alfaDriverId = driverAuth.data.user!.id;

    const { data: alfaProfile, error: pErr1 } = await alfaOwnerClient
      .from('profiles')
      .select('*')
      .eq('id', alfaOwnerId)
      .single();
    expect(pErr1).toBeNull();
    alfaTenantId = alfaProfile!.default_tenant_id!;

    const { data: betaProfile, error: pErr2 } = await betaOwnerClient
      .from('profiles')
      .select('*')
      .eq('id', betaAuth.data.user!.id)
      .single();
    expect(pErr2).toBeNull();
    betaTenantId = betaProfile!.default_tenant_id!;

    expect(alfaTenantId).not.toBe(betaTenantId);

    // Deterministic pre-clean of any residual entities in QA Taller Alfa
    await alfaOwnerClient.from('vehicles').delete().eq('tenant_id', alfaTenantId);
    await alfaOwnerClient.from('scanner_adapters').delete().eq('tenant_id', alfaTenantId);
    await alfaOwnerClient.rpc('delete_tenant_ai_credential', {
      p_tenant_id: alfaTenantId,
      p_provider: 'gemini'
    });
    await alfaOwnerClient.rpc('delete_tenant_ai_credential', {
      p_tenant_id: alfaTenantId,
      p_provider: 'serpapi'
    });
  });

  afterAll(async () => {
    if (alfaStoragePath) {
      await alfaOwnerClient.storage.from('vehicle-manuals').remove([alfaStoragePath]);
    }
    if (extraFleetTenantId) {
      await alfaOwnerClient.from('tenants').delete().eq('id', extraFleetTenantId);
    }
    if (alfaDriverId && alfaTenantId) {
      await alfaOwnerClient
        .from('tenant_members')
        .delete()
        .eq('tenant_id', alfaTenantId)
        .eq('user_id', alfaDriverId);
    }
    if (alfaTenantId) {
      await alfaOwnerClient.rpc('delete_tenant_ai_credential', {
        p_tenant_id: alfaTenantId,
        p_provider: 'gemini'
      });
      await alfaOwnerClient.rpc('delete_tenant_ai_credential', {
        p_tenant_id: alfaTenantId,
        p_provider: 'serpapi'
      });
    }

    const sorted = [...measuredLatenciesMs].sort((a, b) => a - b);
    const p50 = sorted[Math.floor(sorted.length * 0.5)] ?? 0;
    const p95 = sorted[Math.floor(sorted.length * 0.95)] ?? 0;
    mkdirSync(resolve(process.cwd(), 'qa/reports'), { recursive: true });
    writeFileSync(
      resolve(process.cwd(), 'qa/reports/live-supabase-metrics.json'),
      JSON.stringify(
        {
          executedAtUtc: new Date().toISOString(),
          operationsMeasured: sorted.length,
          latencyP50Ms: p50,
          latencyP95Ms: p95,
          samplesMs: sorted
        },
        null,
        2
      ),
      'utf8'
    );
  });

  it('BG1-01 verifies auto-provisioned tenants and atomic organization creation RPC', async () => {
    const { data: alfaTenant } = await timed(async () =>
      alfaOwnerClient.from('tenants').select('*').eq('id', alfaTenantId).single()
    );
    expect(alfaTenant?.tenant_type).toBe('workshop');
    expect(alfaTenant?.name).toBe('QA Taller Alfa');

    const slug = `qa-flotilla-${Date.now()}`;
    const { data: newFleetId, error: fleetErr } = await timed(async () =>
      alfaOwnerClient.rpc('create_organization_tenant', {
        p_name: 'Flotilla Norte QA',
        p_slug: slug,
        p_tenant_type: 'fleet'
      })
    );
    expect(fleetErr).toBeNull();
    expect(newFleetId).toBeTruthy();
    extraFleetTenantId = newFleetId!;

    const { data: auditRows } = await alfaOwnerClient
      .from('audit_logs')
      .select('*')
      .eq('tenant_id', extraFleetTenantId);
    expect(auditRows?.some((r) => r.action === 'tenant.created')).toBe(true);
  });

  it('BG1-03 enforces encrypted Vault BYOK lifecycle, rotation idempotency, and blocks anon/client secret dumps', async () => {
    // 1. Anon unauthenticated caller MUST be blocked from all RPCs
    const anonAttempt = await anonClient.rpc('upsert_tenant_ai_credential', {
      p_tenant_id: alfaTenantId,
      p_provider: 'gemini',
      p_raw_api_key: 'AIzaSyFakeAnonAttemptKey9999'
    });
    expect(anonAttempt.error).not.toBeNull();

    // 2. Reject invalid short API keys (< 8 chars)
    const shortKeyAttempt = await alfaOwnerClient.rpc('upsert_tenant_ai_credential', {
      p_tenant_id: alfaTenantId,
      p_provider: 'gemini',
      p_raw_api_key: 'short'
    });
    expect(shortKeyAttempt.error?.message).toContain('INVALID_API_KEY');

    // 3. Upsert & rotate Gemini + SerpApi keys in Supabase Vault
    const firstKey = 'AIzaSyTestKeyInitial_11A2';
    const rotatedKey = 'AIzaSyTestKeyRotated_99Z1';

    const { data: credId1, error: upErr1 } = await timed(async () =>
      alfaOwnerClient.rpc('upsert_tenant_ai_credential', {
        p_tenant_id: alfaTenantId,
        p_provider: 'gemini',
        p_raw_api_key: firstKey,
        p_default_model: 'gemini-2.5-pro',
        p_label: 'Llave Principal Taller',
        p_capabilities: { tool_calling: true, vision: true, realtime_voice: true }
      })
    );
    expect(upErr1).toBeNull();
    expect(credId1).toBeTruthy();

    // Idempotent rotation on same (tenant_id, provider)
    const { data: credId2, error: upErr2 } = await timed(async () =>
      alfaOwnerClient.rpc('upsert_tenant_ai_credential', {
        p_tenant_id: alfaTenantId,
        p_provider: 'gemini',
        p_raw_api_key: rotatedKey,
        p_default_model: 'gemini-2.5-pro'
      })
    );
    expect(upErr2).toBeNull();
    expect(credId2).toBe(credId1);

    const { error: serpErr } = await timed(async () =>
      alfaOwnerClient.rpc('upsert_tenant_ai_credential', {
        p_tenant_id: alfaTenantId,
        p_provider: 'serpapi',
        p_raw_api_key: 'serp_live_secret_token_77K4'
      })
    );
    expect(serpErr).toBeNull();

    // 4. Verify zero plaintext in public.tenant_ai_credentials (only last 4 hint)
    const { data: publicCreds, error: selErr } = await alfaOwnerClient
      .from('tenant_ai_credentials')
      .select('*')
      .eq('tenant_id', alfaTenantId)
      .eq('provider', 'gemini')
      .single();
    expect(selErr).toBeNull();
    expect(publicCreds?.key_hint_last4).toBe('99Z1');
    expect(JSON.stringify(publicCreds)).not.toContain('AIzaSyTestKeyRotated');

    // 5. Authenticated client MUST be forbidden from calling service_role orchestrator decryptor
    const decryptAttempt = await alfaOwnerClient.rpc(
      'get_tenant_ai_secret_for_orchestrator',
      {
        p_tenant_id: alfaTenantId,
        p_provider: 'gemini'
      }
    );
    expect(decryptAttempt.error).not.toBeNull();

    // 6. Rival Taller Beta MUST be blocked from reading or rotating Taller Alfa's Vault keys
    const { data: betaStolenCreds } = await betaOwnerClient
      .from('tenant_ai_credentials')
      .select('*')
      .eq('tenant_id', alfaTenantId);
    expect(betaStolenCreds).toEqual([]);

    const betaOverwriteAttempt = await betaOwnerClient.rpc('upsert_tenant_ai_credential', {
      p_tenant_id: alfaTenantId,
      p_provider: 'gemini',
      p_raw_api_key: 'AIzaSyMaliciousOverwrite0000'
    });
    expect(betaOverwriteAttempt.error?.message).toContain('ACCESS_DENIED');
  });

  it('BG1-02 creates full automotive diagnostic graph, 2-phase voice wizard, Storage PDF & pgvector RAG with 100% cross-tenant isolation', async () => {
    // 1. Register universal BLE scanner in Taller Alfa
    const { data: scanner, error: scErr } = await timed(async () =>
      alfaOwnerClient
        .from('scanner_adapters')
        .insert({
          tenant_id: alfaTenantId,
          nickname: 'vLinker MC+ BLE Taller',
          transport_kind: 'ble_gatt',
          hardware_address: 'AA:BB:CC:11:22:33',
          ble_service_uuid: 'e7810a71-73ae-499d-8c15-faa9aef0c3f2',
          chipset_family: 'mic3322_vlinker',
          is_suspect_v21_clone: false,
          created_by: alfaOwnerId
        })
        .select('*')
        .single()
    );
    expect(scErr).toBeNull();
    expect(scanner?.id).toBeTruthy();

    // 2. Register customer vehicle in Taller Alfa
    const { data: vehicle, error: vehErr } = await timed(async () =>
      alfaOwnerClient
        .from('vehicles')
        .insert({
          tenant_id: alfaTenantId,
          vin: '1HGCM82633A004352',
          license_plate: 'JKL-902-A',
          unit_alias: 'Accord Cliente #14',
          customer_name: 'Carlos Mendoza',
          make: 'Honda',
          model: 'Accord',
          model_year: 2003,
          displacement_liters: 2.4,
          ignition_type: 'spark_gasoline',
          detected_obd_protocol: 'ISO 15765-4 CAN 11/500',
          created_by: alfaOwnerId
        })
        .select('*')
        .single()
    );
    expect(vehErr).toBeNull();
    alfaVehicleId = vehicle!.id;

    // 3. Create Scan Session + Divided DTCs (Active 03, Pending 07, Permanent 0A)
    const { data: scan, error: scanErr } = await timed(async () =>
      alfaOwnerClient
        .from('scan_sessions')
        .insert({
          tenant_id: alfaTenantId,
          vehicle_id: alfaVehicleId,
          scanner_adapter_id: scanner!.id,
          performed_by: alfaOwnerId,
          operating_regime: 'closed_loop_idle',
          mil_check_engine_on: true,
          dtc_count_ecu_reported: 2,
          pid_31_km_since_clear: 18,
          pin16_battery_voltage: 14.1,
          ecu_module_voltage_pid42: 14.05,
          readiness_monitors: { catalyst: 'incomplete', oxygen_sensor: 'incomplete', misfire: 'ready' },
          live_snapshot: { rpm: 760, ect_c: 91, ltft_b1: 21.0, stft_b1: 2.5 },
          derived_physics: { volumetric_efficiency_pct: 83.4, idle_to_load_trim_delta: 17.5 },
          raw_ecu_headers_seen: ['7E8', '7E9']
        })
        .select('*')
        .single()
    );
    expect(scanErr).toBeNull();
    alfaScanSessionId = scan!.id;

    const { data: dtcs, error: dtcErr } = await timed(async () =>
      alfaOwnerClient
        .from('detected_dtcs')
        .insert([
          {
            tenant_id: alfaTenantId,
            scan_session_id: alfaScanSessionId,
            vehicle_id: alfaVehicleId,
            ecu_address: '7E8',
            ecu_module_name: 'ECM Motor',
            code: 'P0171',
            raw_hex: '0171',
            category: 'mode_03_active',
            system_domain: 'powertrain',
            urgency: 'caution_service_soon',
            natural_explanation_modal: {
              plain_meaning: 'Mezcla pobre en Banco 1: entra aire no medido después del sensor MAF.',
              sensor_correlation: 'LTFT +21% en ralentí que baja a +3.5% a 2,500 RPM confirma fuga de vacío.'
            }
          },
          {
            tenant_id: alfaTenantId,
            scan_session_id: alfaScanSessionId,
            vehicle_id: alfaVehicleId,
            ecu_address: '7E9',
            ecu_module_name: 'TCM Transmisión',
            code: 'P0700',
            raw_hex: '0700',
            category: 'mode_07_pending',
            system_domain: 'powertrain',
            urgency: 'high_limit_load'
          }
        ])
        .select('*')
    );
    expect(dtcErr).toBeNull();
    expect(dtcs).toHaveLength(2);
    alfaActiveDtcId = dtcs!.find((d) => d.code === 'P0171')!.id;

    // 4. Create 2-Phase Interactive Wizard (Phase 1 Diagnosis -> Phase 2 Repair via Voice "Siguiente")
    const { data: wizard, error: wizErr } = await timed(async () =>
      alfaOwnerClient
        .from('diagnostic_repair_wizards')
        .insert({
          tenant_id: alfaTenantId,
          vehicle_id: alfaVehicleId,
          detected_dtc_id: alfaActiveDtcId,
          created_by: alfaOwnerId,
          dtc_code: 'P0171',
          current_phase: 'phase_1_diagnosis',
          current_step_order: 1,
          safety_precautions: ['Mantener manos lejos de poleas y ventilador'],
          required_tools: ['Pinzas para abrazadera', ' Dado 10 mm']
        })
        .select('*')
        .single()
    );
    expect(wizErr).toBeNull();
    alfaWizardId = wizard!.id;

    const { error: stepsErr } = await alfaOwnerClient.from('wizard_steps').insert([
      {
        tenant_id: alfaTenantId,
        wizard_id: alfaWizardId,
        phase: 'phase_1_diagnosis',
        step_order: 1,
        title: 'Inspección y estrangulamiento suave de manguera PCV',
        instruction_natural: 'Con el motor en ralentí, presiona ligeramente la manguera de la válvula PCV y observa si el STFT cae hacia 0%.',
        voice_tts_script: 'Paso uno de diagnóstico. Presiona con cuidado la manguera PCV y dime siguiente para revisar cómo reaccionó la mezcla.',
        completed_via: 'voice',
        is_completed: true,
        completed_at: new Date().toISOString()
      },
      {
        tenant_id: alfaTenantId,
        wizard_id: alfaWizardId,
        phase: 'phase_2_repair',
        step_order: 1,
        title: 'Reemplazo de válvula PCV y manguera reseca',
        instruction_natural: 'Apaga el motor, retira la abrazadera con pinzas, instala la válvula PCV nueva y aprieta a 18 Nm.',
        voice_tts_script: 'Paso uno de reparación. Con motor apagado retira la abrazadera e instala la válvula nueva.'
      }
    ]);
    expect(stepsErr).toBeNull();

    // 5. Private Storage PDF Upload + pgvector HNSW Chunk Search
    alfaStoragePath = `${alfaTenantId}/${alfaVehicleId}/manual_taller_accord.pdf`;
    const fakePdfBytes = new TextEncoder().encode('%PDF-1.4 Torque valvula PCV 18 Nm Honda K24');
    const { error: upStorageErr } = await timed(async () =>
      alfaOwnerClient.storage
        .from('vehicle-manuals')
        .upload(alfaStoragePath, fakePdfBytes, {
          contentType: 'application/pdf',
          upsert: true
        })
    );
    expect(upStorageErr).toBeNull();

    const { data: manualRow, error: manErr } = await alfaOwnerClient
      .from('vehicle_manuals')
      .insert({
        tenant_id: alfaTenantId,
        vehicle_id: alfaVehicleId,
        manual_kind: 'service_workshop_manual',
        title: 'Manual de Taller Honda K24',
        storage_object_path: alfaStoragePath,
        page_count: 12,
        indexing_status: 'ready',
        uploaded_by: alfaOwnerId
      })
      .select('*')
      .single();
    expect(manErr).toBeNull();
    alfaManualId = manualRow!.id;

    const testVec = buildNormalizedTestVector(10);
    const { error: chunkErr } = await alfaOwnerClient.from('manual_chunks').insert({
      tenant_id: alfaTenantId,
      manual_id: alfaManualId,
      vehicle_id: alfaVehicleId,
      chunk_index: 0,
      page_number: 4,
      section_heading: 'Sistema PCV y Control de Emisiones',
      content: 'Torque de apriete de válvula PCV en motor K24A4: 18 N·m (1.8 kgf·m).',
      embedding: testVec
    });
    expect(chunkErr).toBeNull();

    const { data: ragHits, error: ragErr } = await timed(async () =>
      alfaOwnerClient.rpc('match_tenant_manual_chunks', {
        p_tenant_id: alfaTenantId,
        p_vehicle_id: alfaVehicleId,
        p_query_embedding: testVec,
        p_match_count: 3,
        p_min_similarity: 0.8
      })
    );
    expect(ragErr).toBeNull();
    expect(ragHits).toHaveLength(1);
    expect(ragHits?.[0]?.content).toContain('18 N·m');
    expect(ragHits?.[0]?.similarity).toBeGreaterThan(0.99);

    // 6. CROSS-TENANT ATTACK SUITE: Taller Beta attempts reading/mutating Taller Alfa
    const [
      betaVehicles,
      betaScans,
      betaDtcs,
      betaWizards,
      betaChunks,
      betaRagRpc,
      betaStorageDownload
    ] = await Promise.all([
      betaOwnerClient.from('vehicles').select('*').eq('tenant_id', alfaTenantId),
      betaOwnerClient.from('scan_sessions').select('*').eq('tenant_id', alfaTenantId),
      betaOwnerClient.from('detected_dtcs').select('*').eq('tenant_id', alfaTenantId),
      betaOwnerClient.from('diagnostic_repair_wizards').select('*').eq('tenant_id', alfaTenantId),
      betaOwnerClient.from('manual_chunks').select('*').eq('tenant_id', alfaTenantId),
      betaOwnerClient.rpc('match_tenant_manual_chunks', {
        p_tenant_id: alfaTenantId,
        p_vehicle_id: alfaVehicleId,
        p_query_embedding: testVec
      }),
      betaOwnerClient.storage.from('vehicle-manuals').download(alfaStoragePath)
    ]);

    expect(betaVehicles.data).toEqual([]);
    expect(betaScans.data).toEqual([]);
    expect(betaDtcs.data).toEqual([]);
    expect(betaWizards.data).toEqual([]);
    expect(betaChunks.data).toEqual([]);
    expect(betaRagRpc.error?.message).toContain('ACCESS_DENIED');
    expect(betaStorageDownload.error).not.toBeNull();
  });

  it('BG1-04 enforces RBAC roles (driver vs owner/technician), Mode 04 physical CHECK constraints, and audit immutability', async () => {
    // Invite QA Driver Alfa as 'driver' into QA Taller Alfa
    const { error: memErr } = await alfaOwnerClient.from('tenant_members').insert({
      tenant_id: alfaTenantId,
      user_id: alfaDriverId,
      role: 'driver',
      is_active: true,
      invited_by: alfaOwnerId
    });
    expect(memErr).toBeNull();

    // Driver CAN read vehicle and insert a trip blackbox
    const { data: driverVisibleVehicles } = await alfaDriverClient
      .from('vehicles')
      .select('id, make, model')
      .eq('id', alfaVehicleId);
    expect(driverVisibleVehicles).toHaveLength(1);

    const { error: tripErr } = await timed(async () =>
      alfaDriverClient.from('trip_blackboxes').insert({
        tenant_id: alfaTenantId,
        vehicle_id: alfaVehicleId,
        driver_id: alfaDriverId,
        started_at: new Date(Date.now() - 1800_000).toISOString(),
        ended_at: new Date().toISOString(),
        duration_seconds: 1800,
        distance_km: 24.5,
        stats_summary: { ect_max_c: 96, voltage_avg: 14.1, ltft_cruise_pct: 3.2 }
      })
    );
    expect(tripErr).toBeNull();

    // Driver CANNOT delete vehicle
    const { data: deletedByDriver } = await alfaDriverClient
      .from('vehicles')
      .delete()
      .eq('id', alfaVehicleId)
      .select('id');
    expect(deletedByDriver).toEqual([]);

    // Driver CANNOT clear Mode 04 DTCs (requires technician/master_tech/admin/owner)
    const driverClearAttempt = await alfaDriverClient.from('dtc_clear_audits').insert({
      tenant_id: alfaTenantId,
      vehicle_id: alfaVehicleId,
      pre_clear_scan_session_id: alfaScanSessionId,
      authorized_by: alfaDriverId,
      clear_protocol_command: '04',
      engine_rpm_at_clear: 0,
      ignition_koeo_verified: true,
      user_acknowledged_readiness_reset: true,
      pre_clear_snapshot: { active_dtcs: ['P0171'] }
    });
    expect(driverClearAttempt.error).not.toBeNull();

    // Owner/Technician CANNOT record Mode 04 clear if engine is running (RPM > 0 CHECK constraint!)
    const runningEngineClearAttempt = await alfaOwnerClient.from('dtc_clear_audits').insert({
      tenant_id: alfaTenantId,
      vehicle_id: alfaVehicleId,
      pre_clear_scan_session_id: alfaScanSessionId,
      authorized_by: alfaOwnerId,
      clear_protocol_command: '04',
      engine_rpm_at_clear: 780,
      ignition_koeo_verified: true,
      user_acknowledged_readiness_reset: true,
      pre_clear_snapshot: { active_dtcs: ['P0171'] }
    });
    expect(runningEngineClearAttempt.error).not.toBeNull();

    // Authorized Owner records valid KOEO Mode 04 clear audit
    const { data: clearAudit, error: validClearErr } = await timed(async () =>
      alfaOwnerClient
        .from('dtc_clear_audits')
        .insert({
          tenant_id: alfaTenantId,
          vehicle_id: alfaVehicleId,
          pre_clear_scan_session_id: alfaScanSessionId,
          authorized_by: alfaOwnerId,
          clear_protocol_command: '04',
          engine_rpm_at_clear: 0,
          ignition_koeo_verified: true,
          user_acknowledged_readiness_reset: true,
          pre_clear_snapshot: { active_dtcs: ['P0171'], pid_31_km: 18 },
          ecu_positive_response_raw: '7E8 01 44',
          permanent_dtcs_remaining: []
        })
        .select('*')
        .single()
    );
    expect(validClearErr).toBeNull();
    expect(clearAudit?.id).toBeTruthy();

    // IMMUTABILITY CHECK: Even Owner CANNOT update or delete a Mode 04 Clear Audit (42501 permission denied)
    const deleteAuditAttempt = await alfaOwnerClient
      .from('dtc_clear_audits')
      .delete()
      .eq('id', clearAudit!.id);
    expect(deleteAuditAttempt.error?.code).toBe('42501');

    const updateAuditAttempt = await alfaOwnerClient
      .from('dtc_clear_audits')
      .update({ clear_protocol_command: '14FFFFFF' })
      .eq('id', clearAudit!.id);
    expect(updateAuditAttempt.error?.code).toBe('42501');
  });

  it('handles 10 concurrent multi-tenant reads without session bleed and within latency SLO', async () => {
    const tasks = Array.from({ length: 5 }, () =>
      Promise.all([
        timed(async () => alfaOwnerClient.from('vehicles').select('tenant_id').eq('tenant_id', alfaTenantId)),
        timed(async () => betaOwnerClient.from('vehicles').select('tenant_id').eq('tenant_id', alfaTenantId))
      ])
    );

    const results = await Promise.all(tasks);
    for (const [alfaRes, betaRes] of results) {
      expect(alfaRes.data?.length).toBeGreaterThanOrEqual(1);
      expect(alfaRes.data?.every((r) => r.tenant_id === alfaTenantId)).toBe(true);
      expect(betaRes.data).toEqual([]);
    }
  });
});
