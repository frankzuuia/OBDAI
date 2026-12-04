import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "@supabase/supabase-js";
import {
  runObdAiCopilotOrchestrator,
  type ChatMessage,
  type LlmProviderId,
  type VisionAttachment
} from "./_shared/ai-orchestrator/orchestrator-loop.ts";
import {
  decodeVinWithNhtsaAndCache,
  type DecodedPowertrainDossier,
  type NormalizedSearchResult,
  type PowertrainCatalogStore,
  type SearchCacheRecord,
  type SearchCacheStore,
  type SearchProviderId
} from "./_shared/ai-orchestrator/search-and-vin.ts";
import type {
  CopilotPersistencePort,
  DtcExplanationModalPayload,
  RagChunkMatch,
  WizardStateSnapshot
} from "./_shared/ai-orchestrator/copilot-tools.ts";

const CORS_HEADERS: Readonly<Record<string, string>> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers":
    "authorization, x-client-info, apikey, content-type, x-obdai-ephemeral-provider-key, x-obdai-ephemeral-search-key",
  "Access-Control-Allow-Methods": "POST, OPTIONS"
};

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...CORS_HEADERS,
      "Content-Type": "application/json"
    }
  });
}

const VALID_PROVIDERS = new Set<LlmProviderId>([
  "gemini",
  "claude",
  "openai",
  "deepseek",
  "qwen",
  "minimax",
  "openrouter"
]);

function extractSearchKeywords(rawQuery: string): string[] {
  const tokens: string[] = [];
  let current = "";
  for (let i = 0; i < rawQuery.length; i += 1) {
    const ch = rawQuery[i]!;
    const code = ch.charCodeAt(0);
    const isAlphaNum =
      (code >= 48 && code <= 57) ||
      (code >= 65 && code <= 90) ||
      (code >= 97 && code <= 122) ||
      code > 127;
    if (isAlphaNum) {
      current += ch.toLowerCase();
    } else {
      if (current.length >= 3 && !tokens.includes(current)) {
        tokens.push(current);
      }
      current = "";
    }
  }
  if (current.length >= 3 && !tokens.includes(current)) {
    tokens.push(current);
  }
  return tokens.slice(0, 6);
}

function splitPageIntoChunks(pageText: string, maxChars = 1800): string[] {
  const trimmed = pageText.trim();
  if (trimmed.length === 0) return [];
  if (trimmed.length <= maxChars) return [trimmed];
  const out: string[] = [];
  let offset = 0;
  while (offset < trimmed.length) {
    out.push(trimmed.slice(offset, offset + maxChars));
    offset += maxChars;
  }
  return out;
}

Deno.serve(async (req: Request): Promise<Response> => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: CORS_HEADERS });
  }

  if (req.method !== "POST") {
    return jsonResponse({ error: "METHOD_NOT_ALLOWED" }, 405);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const supabaseAnonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  const supabaseServiceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  const authHeader = req.headers.get("Authorization") ?? "";

  if (!authHeader.startsWith("Bearer ")) {
    return jsonResponse({ error: "MISSING_BEARER_TOKEN" }, 401);
  }

  const userClient = createClient(supabaseUrl, supabaseAnonKey, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false, autoRefreshToken: false }
  });

  const {
    data: { user },
    error: authError
  } = await userClient.auth.getUser();

  if (authError || !user) {
    return jsonResponse({ error: "INVALID_OR_EXPIRED_JWT" }, 401);
  }

  let payload: Record<string, unknown>;
  try {
    payload = (await req.json()) as Record<string, unknown>;
  } catch {
    return jsonResponse({ error: "INVALID_JSON_BODY" }, 400);
  }

  const tenantId = typeof payload["tenantId"] === "string" ? payload["tenantId"].trim() : "";
  if (tenantId.length !== 36) {
    return jsonResponse({ error: "INVALID_TENANT_ID" }, 400);
  }

  // Enforce Multi-Tenant isolation via user-scoped RLS query
  const { data: tenantRow, error: tenantErr } = await userClient
    .from("tenants")
    .select("id, name, tenant_type")
    .eq("id", tenantId)
    .maybeSingle();

  if (tenantErr || !tenantRow) {
    return jsonResponse({ error: "TENANT_ACCESS_DENIED" }, 403);
  }

  const serviceClient = createClient(supabaseUrl, supabaseServiceKey, {
    auth: { persistSession: false, autoRefreshToken: false }
  });

  const catalogStore: PowertrainCatalogStore = {
    async findByWmiVds(wmiVdsDescriptor: string) {
      const { data } = await serviceClient
        .from("powertrain_catalog")
        .select("*")
        .eq("wmi_vds_descriptor", wmiVdsDescriptor)
        .maybeSingle();
      if (!data) return null;
      return {
        canonicalSignature: data.canonical_signature,
        wmiVdsDescriptor: data.wmi_vds_descriptor ?? wmiVdsDescriptor,
        make: data.make,
        model: data.model,
        modelYear: data.model_year,
        engineCode: data.engine_code,
        displacementLiters: data.displacement_liters,
        cylinders: data.cylinders,
        aspiration: (data.aspiration ?? "naturally_aspirated") as DecodedPowertrainDossier["aspiration"],
        ignitionType: data.ignition_type
      };
    },
    async upsertCatalogDossier(dossier) {
      await serviceClient.from("powertrain_catalog").upsert(
        {
          canonical_signature: dossier.canonicalSignature,
          wmi_vds_descriptor: dossier.wmiVdsDescriptor,
          make: dossier.make,
          model: dossier.model,
          model_year: dossier.modelYear,
          engine_code: dossier.engineCode,
          displacement_liters: dossier.displacementLiters,
          cylinders: dossier.cylinders,
          aspiration: dossier.aspiration,
          ignition_type: dossier.ignitionType
        },
        { onConflict: "canonical_signature" }
      );
    }
  };

  // Mode 1: Direct deterministic VIN decode + catalog cache hydration
  if (payload["mode"] === "decode_vin_direct") {
    const rawVin = typeof payload["vin"] === "string" ? payload["vin"] : "";
    try {
      const dossier = await decodeVinWithNhtsaAndCache({
        rawVin,
        catalogStore
      });
      return jsonResponse({ status: "ok", dossier }, 200);
    } catch (err) {
      return jsonResponse(
        { error: err instanceof Error ? err.message : "VIN_DECODE_FAILED" },
        422
      );
    }
  }

  // Mode 1B: Automatic zero-touch PDF manual text extraction & RAG chunk indexing
  if (payload["mode"] === "index_vehicle_manual") {
    const manualId = typeof payload["manualId"] === "string" ? payload["manualId"].trim() : "";
    if (manualId.length !== 36) {
      return jsonResponse({ error: "INVALID_MANUAL_ID" }, 400);
    }

    const { data: manualRow, error: manualErr } = await serviceClient
      .from("vehicle_manuals")
      .select("id, tenant_id, vehicle_id, title, storage_object_path")
      .eq("id", manualId)
      .eq("tenant_id", tenantId)
      .maybeSingle();

    if (manualErr || !manualRow) {
      return jsonResponse({ error: "MANUAL_NOT_FOUND_FOR_TENANT" }, 404);
    }

    const { data: pdfBlob, error: dlErr } = await serviceClient.storage
      .from("vehicle-manuals")
      .download(manualRow.storage_object_path);

    if (dlErr || !pdfBlob) {
      return jsonResponse({ error: `STORAGE_DOWNLOAD_FAILED:${dlErr?.message ?? "empty"}` }, 422);
    }

    let totalPages = 1;
    let pagesText: string[] = [];

    try {
      const { extractText } = await import("unpdf");
      const pdfBytes = new Uint8Array(await pdfBlob.arrayBuffer());
      const extracted = await extractText(pdfBytes, { mergePages: false });
      totalPages = typeof extracted.totalPages === "number" && extracted.totalPages > 0
        ? extracted.totalPages
        : (Array.isArray(extracted.text) ? extracted.text.length : 1);
      pagesText = Array.isArray(extracted.text)
        ? extracted.text.map((p: unknown) => String(p ?? ""))
        : [String(extracted.text ?? "")];
    } catch (parseErr) {
      pagesText = [
        `Manual técnico PDF (${manualRow.title}). Nota: documento con diagramas escaneados o compresión especial (${parseErr instanceof Error ? parseErr.message : "binario"}).`
      ];
    }

    const chunkRows: Array<Record<string, unknown>> = [];
    let chunkIndex = 0;

    for (let pageIdx = 0; pageIdx < pagesText.length; pageIdx += 1) {
      const segments = splitPageIntoChunks(pagesText[pageIdx] ?? "");
      for (const seg of segments) {
        const firstLine = seg.split("\n")[0]?.trim().slice(0, 120) || `Página ${pageIdx + 1}`;
        chunkRows.push({
          tenant_id: tenantId,
          manual_id: manualRow.id,
          vehicle_id: manualRow.vehicle_id ?? null,
          chunk_index: chunkIndex,
          page_number: pageIdx + 1,
          section_heading: firstLine,
          content: seg
        });
        chunkIndex += 1;
        if (chunkRows.length >= 600) break;
      }
      if (chunkRows.length >= 600) break;
    }

    if (chunkRows.length === 0) {
      chunkRows.push({
        tenant_id: tenantId,
        manual_id: manualRow.id,
        vehicle_id: manualRow.vehicle_id ?? null,
        chunk_index: 0,
        page_number: 1,
        section_heading: manualRow.title,
        content: `Manual PDF cargado: ${manualRow.title} (${totalPages} páginas, diagramas gráficos/escaneados).`
      });
    }

    await serviceClient
      .from("manual_chunks")
      .delete()
      .eq("manual_id", manualRow.id)
      .eq("tenant_id", tenantId);

    for (let offset = 0; offset < chunkRows.length; offset += 100) {
      const batch = chunkRows.slice(offset, offset + 100);
      const { error: insErr } = await serviceClient.from("manual_chunks").insert(batch);
      if (insErr) {
        return jsonResponse({ error: `CHUNK_INSERT_FAILED:${insErr.message}` }, 500);
      }
    }

    await serviceClient
      .from("vehicle_manuals")
      .update({
        page_count: totalPages,
        indexing_status: "ready"
      })
      .eq("id", manualRow.id)
      .eq("tenant_id", tenantId);

    return jsonResponse(
      {
        status: "ok",
        manualId: manualRow.id,
        totalPages,
        chunksIndexed: chunkRows.length,
        indexingStatus: "ready"
      },
      200
    );
  }

  // Mode 2: Full Multi-Provider BYOK Copilot Turn
  const rawProvider = typeof payload["provider"] === "string" ? payload["provider"].trim().toLowerCase() : "gemini";
  if (!VALID_PROVIDERS.has(rawProvider as LlmProviderId)) {
    return jsonResponse({ error: `UNSUPPORTED_AI_PROVIDER:${rawProvider}` }, 400);
  }
  const provider = rawProvider as LlmProviderId;

  // Resolve BYOK API Key: Ephemeral Android Keystore header OR encrypted Supabase Vault
  const ephemeralKey = (req.headers.get("x-obdai-ephemeral-provider-key") ?? "").trim();
  let resolvedApiKey = ephemeralKey;
  let vaultDefaultModel: string | null = null;

  if (resolvedApiKey.length < 8) {
    const { data: vaultRows, error: vaultErr } = await serviceClient.rpc(
      "get_tenant_ai_secret_for_orchestrator",
      {
        p_tenant_id: tenantId,
        p_provider: provider
      }
    );
    if (vaultErr || !Array.isArray(vaultRows) || vaultRows.length === 0) {
      return jsonResponse({ error: `BYOK_CREDENTIAL_NOT_FOUND:${provider}` }, 422);
    }
    resolvedApiKey = String(vaultRows[0].decrypted_api_key ?? "");
    vaultDefaultModel = vaultRows[0].default_model ?? null;
  }

  // Resolve Search Provider & Key (SerpApi default -> Serper.dev / Tavily ready)
  const configuredSearchEnv = (Deno.env.get("SEARCH_PROVIDER") ?? "serpapi").toLowerCase();
  const searchProvider: SearchProviderId =
    configuredSearchEnv === "serper" || configuredSearchEnv === "tavily"
      ? configuredSearchEnv
      : "serpapi";

  let resolvedSearchKey = (req.headers.get("x-obdai-ephemeral-search-key") ?? "").trim();
  if (resolvedSearchKey.length < 8) {
    const { data: searchVault } = await serviceClient.rpc(
      "get_tenant_ai_secret_for_orchestrator",
      {
        p_tenant_id: tenantId,
        p_provider: searchProvider
      }
    );
    if (Array.isArray(searchVault) && searchVault.length > 0) {
      resolvedSearchKey = String(searchVault[0].decrypted_api_key ?? "");
    } else {
      const envKeyMap: Record<SearchProviderId, string> = {
        serpapi: Deno.env.get("SERPAPI_API_KEY") ?? "",
        serper: Deno.env.get("SERPER_API_KEY") ?? "",
        tavily: Deno.env.get("TAVILY_API_KEY") ?? ""
      };
      resolvedSearchKey = envKeyMap[searchProvider];
    }
  }

  const searchCacheStore: SearchCacheStore = {
    async findValidEntry(cacheKeyHash: string, nowIso: string) {
      const { data } = await serviceClient
        .from("automotive_search_cache")
        .select("*")
        .eq("cache_key_hash", cacheKeyHash)
        .gt("expires_at", nowIso)
        .maybeSingle();
      if (!data) return null;
      await serviceClient
        .from("automotive_search_cache")
        .update({ hit_count: (data.hit_count ?? 0) + 1 })
        .eq("id", data.id);
      return {
        cacheKeyHash: data.cache_key_hash,
        provider: data.provider as SearchProviderId,
        searchEngine: data.search_engine as SearchCacheRecord["searchEngine"],
        canonicalPowertrainSig: data.canonical_powertrain_sig,
        dtcCode: data.dtc_code,
        normalizedQuery: data.normalized_query,
        resultsPayload: (data.results_payload ?? []) as NormalizedSearchResult[],
        expiresAtIso: data.expires_at
      };
    },
    async saveEntry(record: SearchCacheRecord) {
      await serviceClient.from("automotive_search_cache").upsert(
        {
          cache_key_hash: record.cacheKeyHash,
          provider: record.provider,
          search_engine: record.searchEngine,
          canonical_powertrain_sig: record.canonicalPowertrainSig,
          dtc_code: record.dtcCode,
          normalized_query: record.normalizedQuery,
          results_payload: record.resultsPayload,
          expires_at: record.expiresAtIso
        },
        { onConflict: "cache_key_hash" }
      );
    }
  };

  const vehicleId = typeof payload["vehicleId"] === "string" ? payload["vehicleId"] : null;

  const persistence: CopilotPersistencePort = {
    tenantId,
    vehicleId,
    catalogStore,
    searchCacheStore,
    async searchManualChunks(queryText: string, matchCount: number): Promise<readonly RagChunkMatch[]> {
      const limitCount = Math.min(Math.max(matchCount, 1), 10);
      const keywords = extractSearchKeywords(queryText);

      let q = userClient
        .from("manual_chunks")
        .select("id, page_number, section_heading, content, vehicle_id, vehicle_manuals(title)")
        .eq("tenant_id", tenantId);

      if (keywords.length > 0) {
        const orFilter = keywords.map((kw) => `content.ilike.%${kw}%`).join(",");
        q = q.or(orFilter);
      } else {
        q = q.ilike("content", `%${queryText.slice(0, 60)}%`);
      }

      const { data } = await q.limit(35);
      const filtered = (data ?? []).filter((row: Record<string, unknown>) => {
        if (!vehicleId) return true;
        return row["vehicle_id"] === null || row["vehicle_id"] === vehicleId;
      });

      const scored = filtered
        .map((row: Record<string, unknown>) => {
          const textLower = String(row["content"] ?? "").toLowerCase();
          const headingLower = String(row["section_heading"] ?? "").toLowerCase();
          let hits = 0;
          for (const kw of keywords) {
            if (textLower.includes(kw)) hits += 1;
            if (headingLower.includes(kw)) hits += 0.5;
          }
          const sim = keywords.length > 0 ? Math.min(1.0, hits / keywords.length) : 1.0;
          return {
            chunkId: String(row["id"] ?? ""),
            manualTitle: String((row["vehicle_manuals"] as Record<string, unknown> | null)?.["title"] ?? "Manual"),
            pageNumber: typeof row["page_number"] === "number" ? row["page_number"] : null,
            sectionHeading: typeof row["section_heading"] === "string" ? row["section_heading"] : null,
            content: String(row["content"] ?? ""),
            similarity: Math.round(sim * 100) / 100
          };
        })
        .sort((a, b) => b.similarity - a.similarity)
        .slice(0, limitCount);

      return scored;
    },
    async saveDtcModalExplanation(detectedDtcId: string | null, modal: DtcExplanationModalPayload) {
      if (!detectedDtcId) return;
      await userClient
        .from("detected_dtcs")
        .update({
          urgency: modal.urgency,
          natural_explanation_modal: modal
        })
        .eq("id", detectedDtcId)
        .eq("tenant_id", tenantId);
    },
    async upsertWizardState(params): Promise<WizardStateSnapshot> {
      let wizardId = params.wizardId ?? null;
      if (!wizardId && vehicleId) {
        const { data: inserted } = await userClient
          .from("diagnostic_repair_wizards")
          .insert({
            tenant_id: tenantId,
            vehicle_id: vehicleId,
            created_by: user.id,
            dtc_code: params.dtcCode,
            current_phase: params.phase,
            current_step_order: params.currentStepOrder,
            confirmed_root_cause: params.confirmedRootCause ?? null,
            safety_precautions: params.safetyPrecautions ? [...params.safetyPrecautions] : [],
            required_tools: params.requiredTools ? [...params.requiredTools] : [],
            ai_provider_used: provider
          })
          .select("id")
          .single();
        wizardId = inserted?.id ?? null;
      } else if (wizardId) {
        await userClient
          .from("diagnostic_repair_wizards")
          .update({
            current_phase: params.phase,
            current_step_order: params.currentStepOrder,
            ...(params.confirmedRootCause ? { confirmed_root_cause: params.confirmedRootCause } : {})
          })
          .eq("id", wizardId)
          .eq("tenant_id", tenantId);
      }

      if (wizardId && params.steps && params.steps.length > 0 && params.phase !== "completed_verified") {
        const stepRows = params.steps.map((s) => ({
          tenant_id: tenantId,
          wizard_id: wizardId!,
          phase: params.phase,
          step_order: s.stepOrder,
          title: s.title,
          instruction_natural: s.instructionNatural,
          voice_tts_script: s.voiceTtsScript,
          safety_warning: s.safetyWarning ?? null
        }));
        await userClient
          .from("wizard_steps")
          .upsert(stepRows, { onConflict: "wizard_id,phase,step_order" });
      }

      return {
        wizardId: wizardId ?? "ephemeral-wizard",
        dtcCode: params.dtcCode,
        currentPhase: params.phase,
        currentStepOrder: params.currentStepOrder,
        confirmedRootCause: params.confirmedRootCause ?? null,
        safetyPrecautions: params.safetyPrecautions ?? [],
        requiredTools: params.requiredTools ?? [],
        steps: params.steps ?? []
      };
    }
  };

  const userPrompt = typeof payload["userPrompt"] === "string" ? payload["userPrompt"].trim() : "";
  if (userPrompt.length === 0) {
    return jsonResponse({ error: "EMPTY_USER_PROMPT" }, 400);
  }

  try {
    const sessionResult = await runObdAiCopilotOrchestrator({
      provider,
      apiKey: resolvedApiKey,
      model:
        typeof payload["model"] === "string" && payload["model"].trim().length > 0
          ? payload["model"].trim()
          : vaultDefaultModel,
      locale: typeof payload["locale"] === "string" ? payload["locale"] : "es-MX",
      conversationHistory: Array.isArray(payload["conversationHistory"])
        ? (payload["conversationHistory"] as ChatMessage[])
        : [],
      userPrompt,
      telemetryContextJson:
        payload["telemetryContext"] && typeof payload["telemetryContext"] === "object"
          ? (payload["telemetryContext"] as Record<string, unknown>)
          : null,
      images: Array.isArray(payload["images"])
        ? (payload["images"] as VisionAttachment[])
        : undefined,
      toolRuntime: {
        persistence,
        searchProvider,
        searchApiKey: resolvedSearchKey
      }
    });

    return jsonResponse({ status: "ok", ...sessionResult }, 200);
  } catch (err) {
    const message = err instanceof Error ? err.message : "ORCHESTRATOR_RUNTIME_ERROR";
    return jsonResponse({ error: message }, 502);
  }
});
