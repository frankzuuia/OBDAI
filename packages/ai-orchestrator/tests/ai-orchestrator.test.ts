import { describe, expect, it } from 'vitest';
import {
  OBDAI_COPILOT_TOOLS,
  PROVIDER_SPECS,
  buildQuantumMechanicSystemPrompt,
  computeSearchCacheKeyHash,
  decodeVinWithNhtsaAndCache,
  executeAutomotiveWebSearch,
  executeCopilotToolCall,
  invokeByokLlmTurn,
  normalizeQueryWhitespace,
  resolveAnthropicMaxOutputCeiling,
  runObdAiCopilotOrchestrator,
  supportsVisionForModel,
  type SearchCacheRecord,
  type SearchCacheStore,
  type SideEffectArtifacts
} from '../src/index.js';

function jsonHttpResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json' }
  });
}

describe('BYOK Multi-Provider LLM Gateway & Anti-Truncation Engine (BG2-01, BG2-02)', () => {
  it('verifies independent official endpoint URLs, protocols, and default models for all 7 providers', () => {
    expect(PROVIDER_SPECS).toEqual({
      gemini: {
        provider: 'gemini',
        protocol: 'openai_compatible',
        endpointUrl: 'https://generativelanguage.googleapis.com/v1beta/openai/chat/completions',
        defaultModel: 'gemini-2.5-pro',
        supportsVisionByDefault: true
      },
      claude: {
        provider: 'claude',
        protocol: 'anthropic_messages',
        endpointUrl: 'https://api.anthropic.com/v1/messages',
        defaultModel: 'claude-sonnet-4-20250514',
        supportsVisionByDefault: true
      },
      openai: {
        provider: 'openai',
        protocol: 'openai_compatible',
        endpointUrl: 'https://api.openai.com/v1/chat/completions',
        defaultModel: 'gpt-4.1',
        supportsVisionByDefault: true
      },
      deepseek: {
        provider: 'deepseek',
        protocol: 'openai_compatible',
        endpointUrl: 'https://api.deepseek.com/chat/completions',
        defaultModel: 'deepseek-chat',
        supportsVisionByDefault: false
      },
      qwen: {
        provider: 'qwen',
        protocol: 'openai_compatible',
        endpointUrl: 'https://dashscope-intl.aliyuncs.com/compatible-mode/v1/chat/completions',
        defaultModel: 'qwen-plus',
        supportsVisionByDefault: false
      },
      minimax: {
        provider: 'minimax',
        protocol: 'openai_compatible',
        endpointUrl: 'https://api.minimax.io/v1/chat/completions',
        defaultModel: 'MiniMax-M3.1-Flash',
        supportsVisionByDefault: false
      },
      openrouter: {
        provider: 'openrouter',
        protocol: 'openai_compatible',
        endpointUrl: 'https://openrouter.ai/api/v1/chat/completions',
        defaultModel: 'openrouter/auto',
        supportsVisionByDefault: true
      }
    });
  });

  it('evaluates multimodal vision support dynamically per provider and model variant', () => {
    expect(supportsVisionForModel('gemini', 'gemini-2.5-pro')).toBe(true);
    expect(supportsVisionForModel('claude', 'claude-sonnet-4-20250514')).toBe(true);
    expect(supportsVisionForModel('openai', 'gpt-4.1')).toBe(true);
    expect(supportsVisionForModel('openrouter', 'openrouter/auto')).toBe(true);

    expect(supportsVisionForModel('qwen', 'qwen-plus')).toBe(false);
    expect(supportsVisionForModel('qwen', 'qwen2.5-vl-72b')).toBe(true);
    expect(supportsVisionForModel('qwen', 'qwen-omni-turbo')).toBe(true);

    expect(supportsVisionForModel('deepseek', 'deepseek-chat')).toBe(false);
    expect(supportsVisionForModel('deepseek', 'deepseek-vl2')).toBe(true);

    expect(supportsVisionForModel('minimax', 'MiniMax-M3.1-Flash')).toBe(false);
    expect(supportsVisionForModel('minimax', 'MiniMax-VL-01')).toBe(true);
    expect(supportsVisionForModel('minimax', 'MiniMax-01')).toBe(true);
  });

  it('assigns dynamic safe Anthropic ceilings (64000 vs 8192) and never imposes arbitrary 4000 limits', () => {
    expect(resolveAnthropicMaxOutputCeiling('claude-3-7-sonnet-20250219')).toBe(64000);
    expect(resolveAnthropicMaxOutputCeiling('claude-sonnet-4-20250514')).toBe(64000);
    expect(resolveAnthropicMaxOutputCeiling('claude-opus-4-20250514')).toBe(64000);
    expect(resolveAnthropicMaxOutputCeiling('claude-4-sonnet')).toBe(64000);
    expect(resolveAnthropicMaxOutputCeiling('claude-3-5-sonnet-20241022')).toBe(8192);
  });

  it('omits max_tokens on OpenAI-compatible providers, formats vision images, and preserves reasoning_content + extra_content', async () => {
    const capturedRequests: Array<{ url: string; headers: Record<string, string>; body: Record<string, unknown> }> = [];

    const mockFetch: typeof fetch = async (input, init) => {
      const url = String(input);
      const headers = (init?.headers ?? {}) as Record<string, string>;
      const body = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
      capturedRequests.push({ url, headers, body });

      return jsonHttpResponse({
        choices: [
          {
            finish_reason: 'tool_calls',
            message: {
              content: null,
              reasoning_content: 'Analizando STFT/LTFT antes de responder',
              extra_content: { google: { thought_signature: 'sig_xyz' } },
              tool_calls: [
                {
                  id: 'call_1',
                  function: {
                    name: 'compute_live_physics_and_audit',
                    arguments: '{"engineRpm":750}'
                  },
                  extra_content: { google: { thought_signature: 'call_sig_1' } }
                }
              ]
            }
          }
        ],
        usage: { prompt_tokens: 120, completion_tokens: 45, total_tokens: 165 }
      });
    };

    const res = await invokeByokLlmTurn({
      provider: 'gemini',
      apiKey: '  AIzaSyValidKey12345  ',
      messages: [
        { role: 'system', content: 'System instruction' },
        {
          role: 'user',
          content: 'Revisa esta manguera',
          images: [{ mediaType: 'image/jpeg', base64Data: 'QUJDRA==' }]
        },
        {
          role: 'assistant',
          content: '',
          reasoningContent: 'Prev thought',
          extraContent: { google: { thought_signature: 'prev_sig' } },
          toolCalls: [
            {
              id: 'prev_call',
              name: 'decode_vin_and_hydrate_dossier',
              argumentsJson: '{"vin":"1HGCM82633A004352"}',
              extraContent: { google: { thought_signature: 'tc_prev' } }
            }
          ]
        },
        {
          role: 'tool',
          toolCallId: 'prev_call',
          toolName: 'decode_vin_and_hydrate_dossier',
          content: '{"status":"ok"}'
        }
      ],
      tools: OBDAI_COPILOT_TOOLS,
      fetchImpl: mockFetch
    });

    expect(capturedRequests).toHaveLength(1);
    const sent = capturedRequests[0]!;
    expect(sent.url).toBe('https://generativelanguage.googleapis.com/v1beta/openai/chat/completions');
    expect(sent.headers['authorization']).toBe('Bearer AIzaSyValidKey12345');
    expect('max_tokens' in sent.body).toBe(false);
    expect('max_completion_tokens' in sent.body).toBe(false);
    expect(sent.body['tool_choice']).toBe('auto');

    const msgs = sent.body['messages'] as Array<Record<string, unknown>>;
    expect(Array.isArray(msgs[1]?.['content'])).toBe(true);
    expect(msgs[2]?.['reasoning_content']).toBe('Prev thought');
    expect(msgs[2]?.['extra_content']).toEqual({ google: { thought_signature: 'prev_sig' } });

    expect(res.finishReason).toBe('tool_calls');
    expect(res.reasoningContent).toBe('Analizando STFT/LTFT antes de responder');
    expect(res.extraContent).toEqual({ google: { thought_signature: 'sig_xyz' } });
    expect(res.toolCalls[0]?.extraContent).toEqual({ google: { thought_signature: 'call_sig_1' } });
    expect(res.usage).toEqual({ promptTokens: 120, completionTokens: 45, totalTokens: 165 });
    expect(res.continuationSegmentsCount).toBe(0);
  });

  it('translates Anthropic /v1/messages protocol (system, images, tool_use, tool_result, thinking) accurately', async () => {
    let capturedBody: Record<string, unknown> = {};
    let capturedHeaders: Record<string, string> = {};

    const mockAnthropic: typeof fetch = async (_input, init) => {
      capturedHeaders = (init?.headers ?? {}) as Record<string, string>;
      capturedBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
      return jsonHttpResponse({
        stop_reason: 'end_turn',
        content: [
          { type: 'thinking', thinking: 'Cálculo de vacío confirmado' },
          { type: 'text', text: 'Diagnóstico listo: válvula PCV.' }
        ],
        usage: { input_tokens: 200, output_tokens: 60 }
      });
    };

    const res = await invokeByokLlmTurn({
      provider: 'claude',
      apiKey: 'sk-ant-valid-key-9999',
      model: 'claude-sonnet-4-20250514',
      messages: [
        { role: 'system', content: 'Regla 1' },
        {
          role: 'user',
          content: 'Foto del cofre',
          images: [{ mediaType: 'image/png', base64Data: 'UE5H' }]
        },
        {
          role: 'assistant',
          content: 'Consultando sensores',
          toolCalls: [{ id: 'toolu_1', name: 'compute_live_physics_and_audit', argumentsJson: '{"engineRpm":800}' }]
        },
        {
          role: 'tool',
          toolCallId: 'toolu_1',
          toolName: 'compute_live_physics_and_audit',
          content: '{"status":"ok"}'
        }
      ],
      tools: OBDAI_COPILOT_TOOLS,
      fetchImpl: mockAnthropic
    });

    expect(capturedHeaders['x-api-key']).toBe('sk-ant-valid-key-9999');
    expect(capturedHeaders['anthropic-version']).toBe('2023-06-01');
    expect(capturedBody['max_tokens']).toBe(64000);
    expect(capturedBody['system']).toBe('Regla 1');
    expect(res.finishReason).toBe('stop');
    expect(res.content).toBe('Diagnóstico listo: válvula PCV.');
    expect(res.reasoningContent).toBe('Cálculo de vacío confirmado');
    expect(res.usage.totalTokens).toBe(260);
  });

  it('recovers automatically from length/max_tokens truncation without re-enabling tools', async () => {
    let callIdx = 0;
    const payloadsSeen: Array<Record<string, unknown>> = [];

    const truncatingFetch: typeof fetch = async (_url, init) => {
      callIdx += 1;
      payloadsSeen.push(JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>);
      if (callIdx === 1) {
        return jsonHttpResponse({
          choices: [{ finish_reason: 'length', message: { content: 'Paso 1: Apaga el motor y ' } }],
          usage: { prompt_tokens: 50, completion_tokens: 100 }
        });
      }
      return jsonHttpResponse({
        choices: [{ finish_reason: 'stop', message: { content: 'desconecta el borne negativo.' } }],
        usage: { prompt_tokens: 160, completion_tokens: 40 }
      });
    };

    const res = await invokeByokLlmTurn({
      provider: 'deepseek',
      apiKey: 'sk-deepseek-key-1234',
      messages: [{ role: 'user', content: 'Dame el procedimiento' }],
      tools: OBDAI_COPILOT_TOOLS,
      fetchImpl: truncatingFetch
    });

    expect(callIdx).toBe(2);
    expect('tools' in (payloadsSeen[0] ?? {})).toBe(true);
    expect('tools' in (payloadsSeen[1] ?? {})).toBe(false);
    expect(res.content).toBe('Paso 1: Apaga el motor y desconecta el borne negativo.');
    expect(res.finishReason).toBe('stop');
    expect(res.continuationSegmentsCount).toBe(1);
    expect(res.usage).toEqual({ promptTokens: 210, completionTokens: 140, totalTokens: 350 });
  });

  it('rejects short invalid keys and propagates upstream HTTP errors cleanly', async () => {
    await expect(
      invokeByokLlmTurn({
        provider: 'openai',
        apiKey: 'short',
        messages: [{ role: 'user', content: 'Hola' }]
      })
    ).rejects.toThrow('INVALID_BYOK_API_KEY');

    await expect(
      invokeByokLlmTurn({
        provider: 'minimax',
        apiKey: 'sk-minimax-valid-1234',
        messages: [{ role: 'user', content: 'Hola' }],
        fetchImpl: async () => new Response('Unauthorized key', { status: 401 })
      })
    ).rejects.toThrow('LLM_HTTP_ERROR:minimax:401');

    await expect(
      invokeByokLlmTurn({
        provider: 'claude',
        apiKey: 'sk-claude-valid-1234',
        messages: [{ role: 'user', content: 'Hola' }],
        fetchImpl: async () => new Response('Bad request', { status: 400 })
      })
    ).rejects.toThrow('LLM_HTTP_ERROR:claude:400');
  });
});

describe('Automotive Search Gateway (SerpApi -> Serper.dev -> Tavily) & Live NHTSA VIN (BG2-03, BG2-04)', () => {
  it('normalizes whitespace and produces identical provider-agnostic SHA-256 hashes for SerpApi -> Serper migration', async () => {
    expect(normalizeQueryWhitespace('  Nissan \t Versa \n P0171  ')).toBe('nissan versa p0171');

    const h1 = await computeSearchCacheKeyHash({
      provider: 'serpapi',
      searchEngine: 'google',
      canonicalPowertrainSig: ' nissan:versa:2020 ',
      dtcCode: ' p0171 ',
      query: '  Fuga   de vacio  '
    });
    const h2 = await computeSearchCacheKeyHash({
      provider: 'serper',
      searchEngine: 'google',
      canonicalPowertrainSig: 'NISSAN:VERSA:2020',
      dtcCode: 'P0171',
      query: 'fuga de vacio'
    });
    expect(h1).toHaveLength(64);
    expect(h1).toBe(h2);
  });

  it('serves from cache at zero HTTP cost and supports SerpApi (google/pdf/youtube), Serper, and Tavily', async () => {
    const memoryCache = new Map<string, SearchCacheRecord>();
    let networkCalls = 0;

    const cacheStore: SearchCacheStore = {
      async findValidEntry(hash) {
        return memoryCache.get(hash) ?? null;
      },
      async saveEntry(rec) {
        memoryCache.set(rec.cacheKeyHash, rec);
      }
    };

    // 1. SerpApi Google PDF search (cache miss -> populates cache)
    const serpPdf = await executeAutomotiveWebSearch({
      query: 'Nissan Versa 2020 manual taller',
      searchEngine: 'google_pdf',
      provider: 'serpapi',
      apiKey: 'serp_valid_key_12345',
      cacheStore,
      fetchImpl: async (url) => {
        networkCalls += 1;
        expect(String(url)).toContain('serpapi.com/search.json');
        expect(String(url)).toContain('filetype%3Apdf');
        return jsonHttpResponse({
          organic_results: [
            {
              title: 'Manual Oficial Versa 2020',
              link: 'https://nissan.mx/versa-2020.pdf',
              snippet: 'Especificaciones HR16DE'
            }
          ]
        });
      }
    });
    expect(serpPdf.fromCache).toBe(false);
    expect(serpPdf.results[0]?.sourceKind).toBe('pdf_manual');
    expect(networkCalls).toBe(1);

    // 2. Switching provider to 'serper' for the exact same query hits existing Supabase cache!
    const serperCached = await executeAutomotiveWebSearch({
      query: '  nissan   versa 2020 manual taller ',
      searchEngine: 'google_pdf',
      provider: 'serper',
      apiKey: 'serper_key_not_even_called_1234',
      cacheStore,
      fetchImpl: async () => {
        networkCalls += 1;
        throw new Error('Should not hit network on cache hit');
      }
    });
    expect(serperCached.fromCache).toBe(true);
    expect(networkCalls).toBe(1);

    // 3. SerpApi YouTube optional video search
    const ytRes = await executeAutomotiveWebSearch({
      query: 'Cambiar valvula PCV Versa 1.6',
      searchEngine: 'youtube',
      provider: 'serpapi',
      apiKey: 'serp_valid_key_12345',
      fetchImpl: async (url) => {
        expect(String(url)).toContain('engine=youtube');
        return jsonHttpResponse({
          video_results: [
            {
              title: 'Cambio válvula PCV HR16DE',
              link: 'https://youtube.com/watch?v=abc123',
              description: 'Tutorial paso a paso'
            }
          ]
        });
      }
    });
    expect(ytRes.results[0]?.sourceKind).toBe('optional_video');

    // 4. Serper.dev live Google search
    const serperLive = await executeAutomotiveWebSearch({
      query: 'TSB P0171 GM 1.4T',
      searchEngine: 'google',
      provider: 'serper',
      apiKey: 'serper_valid_key_9999',
      fetchImpl: async (url, init) => {
        expect(String(url)).toBe('https://google.serper.dev/search');
        expect((init?.headers as Record<string, string>)['x-api-key']).toBe('serper_valid_key_9999');
        return jsonHttpResponse({
          organic: [{ title: 'Boletín PCV Cruze 1.4T', link: 'https://tsb.example.com/p0171', snippet: 'Tapa punterías' }]
        });
      }
    });
    expect(serperLive.results[0]?.sourceKind).toBe('web_article');

    // 5. Tavily search
    const tavilyLive = await executeAutomotiveWebSearch({
      query: 'Torque bujias Mazda 3 2.5',
      provider: 'tavily',
      apiKey: 'tvly-valid-key-8888',
      fetchImpl: async (url) => {
        expect(String(url)).toBe('https://api.tavily.com/search');
        return jsonHttpResponse({
          results: [{ title: 'Torque SkyActiv-G', url: 'https://mazda.example.com/spec.pdf', content: '20 Nm' }]
        });
      }
    });
    expect(tavilyLive.results[0]?.sourceKind).toBe('pdf_manual');

    await expect(
      executeAutomotiveWebSearch({
        query: 'x',
        provider: 'serpapi',
        apiKey: 'serp_valid_key_12345'
      })
    ).rejects.toThrow('EMPTY_SEARCH_QUERY');

    await expect(
      executeAutomotiveWebSearch({
        query: 'Valid query',
        provider: 'serpapi',
        apiKey: 'short'
      })
    ).rejects.toThrow('MISSING_SEARCH_API_KEY:serpapi');
  });

  it('decodes VIN via NHTSA vPIC across Diesel/Hybrid/Electric/Turbo and caches anonymized WMI+VDS', async () => {
    let savedCatalogCount = 0;
    let stored: Omit<Awaited<ReturnType<typeof decodeVinWithNhtsaAndCache>>, 'checkDigitValid' | 'fromCatalogCache'> | null = null;

    const catalogStore = {
      async findByWmiVds() {
        return stored;
      },
      async upsertCatalogDossier(d: NonNullable<typeof stored>) {
        savedCatalogCount += 1;
        stored = d;
      }
    };

    const decoded = await decodeVinWithNhtsaAndCache({
      rawVin: '1HGCM82633A004352',
      catalogStore,
      fetchImpl: async (url) => {
        expect(String(url)).toContain('vpic.nhtsa.dot.gov/api/vehicles/DecodeVinValuesExtended/1HGCM82633A004352');
        return jsonHttpResponse({
          Results: [
            {
              Make: 'HONDA',
              Model: 'Accord',
              ModelYear: '2003',
              EngineModel: 'K24A4',
              DisplacementL: '2.4',
              EngineCylinders: '4',
              FuelTypePrimary: 'Gasoline',
              FuelTypeSecondary: '',
              Turbo: 'No'
            }
          ]
        });
      }
    });

    expect(decoded.fromCatalogCache).toBe(false);
    expect(decoded.wmiVdsDescriptor).toBe('1HGCM826_3');
    expect(decoded.canonicalSignature).toBe('HONDA:ACCORD:2003:K24A4:2.4L:SPARK_GASOLINE');
    expect(savedCatalogCount).toBe(1);

    // Second call hits catalogStore cache without calling NHTSA
    const fromCache = await decodeVinWithNhtsaAndCache({
      rawVin: '1HGCM82633A999999', // Different private serial 12..17 of same model shares cache!
      catalogStore,
      fetchImpl: async () => {
        throw new Error('Should not call NHTSA on cache hit');
      }
    });
    expect(fromCache.fromCatalogCache).toBe(true);
    expect(fromCache.make).toBe('HONDA');

    // Diesel Turbo variant
    const dieselTurbo = await decodeVinWithNhtsaAndCache({
      rawVin: '1M8GDM9AXKP042788',
      fetchImpl: async () =>
        jsonHttpResponse({
          Results: [
            {
              Make: 'FORD',
              Model: 'Ranger',
              ModelYear: '2022',
              EngineModel: 'PUMA',
              DisplacementL: '3.2',
              EngineCylinders: '5',
              FuelTypePrimary: 'Diesel',
              Turbo: 'Yes'
            }
          ]
        })
    });
    expect(dieselTurbo.ignitionType).toBe('compression_diesel');
    expect(dieselTurbo.aspiration).toBe('turbocharged');

    await expect(
      decodeVinWithNhtsaAndCache({ rawVin: 'BAD_VIN' })
    ).rejects.toThrow('INVALID_VIN:INVALID_LENGTH');
  });
});

describe('7 Native Copilot Tools & Multi-Round Cognitive Orchestrator Loop (BG2-05)', () => {
  it('executes all 7 native tools deterministically and handles malformed/unknown calls gracefully', async () => {
    expect(OBDAI_COPILOT_TOOLS).toHaveLength(7);

    const artifacts: SideEffectArtifacts = {};
    let savedModalCode = '';

    const runtime = {
      searchProvider: 'serpapi' as const,
      searchApiKey: 'serp_valid_test_key_1234',
      persistence: {
        tenantId: '11111111-1111-4111-8111-111111111101',
        async searchManualChunks(q: string) {
          return [
            {
              chunkId: 'c1',
              manualTitle: 'Manual K24',
              pageNumber: 42,
              sectionHeading: 'PCV',
              content: `Resultado para ${q}: 18 Nm`,
              similarity: 0.94
            }
          ];
        },
        async saveDtcModalExplanation(_id: string | null, modal: { dtcCode: string }) {
          savedModalCode = modal.dtcCode;
        }
      },
      fetchImpl: (async () =>
        jsonHttpResponse({
          organic_results: [{ title: 'TSB P0302', link: 'https://tsb.test/p0302', snippet: 'Bobina #2' }]
        })) as typeof fetch
    };

    const badJson = await executeCopilotToolCall('compute_live_physics_and_audit', '{bad', runtime, artifacts);
    expect(badJson).toContain('MALFORMED_TOOL_JSON_ARGUMENTS');

    const unknownTool = await executeCopilotToolCall('non_existent', '{}', runtime, artifacts);
    expect(unknownTool).toContain('UNKNOWN_TOOL:non_existent');

    const physicsOut = JSON.parse(
      await executeCopilotToolCall(
        'compute_live_physics_and_audit',
        JSON.stringify({
          engineRpm: 750,
          vehicleSpeedKmh: 0,
          coolantTempC: 91,
          intakeAirTempC: 30,
          throttlePositionPct: 3,
          mapKpa: 35,
          mafGramsPerSec: 2.8,
          displacementLiters: 2.0,
          closedLoopActive: true,
          stftBank1IdlePct: 3.0,
          ltftBank1IdlePct: 19.0,
          stftBank1Load2500Pct: 1.0,
          ltftBank1Load2500Pct: 3.0,
          pin16Voltage: 14.1,
          pid42EcuModuleVoltage: 14.05,
          hasSmartAlternatorBms: true,
          pid31KmSinceClear: 18,
          incompleteMonitorsCount: 2,
          permanentDtcsCount: 1,
          activeDtcsCount: 1,
          milCheckEngineOn: false
        }),
        runtime,
        artifacts
      )
    ) as { status: string; physics: { operatingRegime: string; usedCarAudit: { recentClearSuspected: boolean } } };
    expect(physicsOut.status).toBe('ok');
    expect(physicsOut.physics.operatingRegime).toBe('closed_loop_idle');
    expect(physicsOut.physics.usedCarAudit.recentClearSuspected).toBe(true);

    const ragOut = JSON.parse(
      await executeCopilotToolCall(
        'search_tenant_manuals_rag',
        JSON.stringify({ queryText: 'valvula PCV', matchCount: 2 }),
        runtime,
        artifacts
      )
    ) as { matches: Array<{ content: string }> };
    expect(ragOut.matches[0]?.content).toContain('18 Nm');

    await executeCopilotToolCall(
      'publish_dtc_explanation_modal',
      JSON.stringify({
        detectedDtcId: 'dtc-uuid-1',
        dtcCode: 'R22376',
        plainMeaningEs: 'Falla en circuito actuador secundario',
        rootCausesInThisEngineEs: ['Conector sulfatado', 'Solenoide abierto'],
        sensorCorrelationEs: 'Caída de voltaje detectada en reposo',
        urgency: 'caution_service_soon',
        canKeepDrivingGuidanceEs: 'Puedes llegar al taller moderando aceleración'
      }),
      runtime,
      artifacts
    );
    expect(savedModalCode).toBe('R22376');
    expect(artifacts.latestModalExplanation?.dtcCode).toBe('R22376');

    await executeCopilotToolCall(
      'manage_two_phase_repair_wizard',
      JSON.stringify({
        dtcCode: 'P0302',
        phase: 'phase_1_diagnosis',
        currentStepOrder: 1,
        safetyPrecautions: ['Motor apagado antes de desconectar bobina'],
        requiredTools: ['Dado 10 mm'],
        steps: [
          {
            stepOrder: 1,
            title: 'Intercambiar bobina 2 con 3',
            instructionNatural: 'Retira el tornillo de 10 mm e intercambia bobinas 2 y 3.',
            voiceTtsScript: 'Paso uno: intercambia la bobina dos con la tres y dime siguiente.'
          }
        ]
      }),
      runtime,
      artifacts
    );
    expect(artifacts.latestWizardSnapshot?.currentPhase).toBe('phase_1_diagnosis');
    expect(artifacts.latestWizardSnapshot?.steps).toHaveLength(1);

    await executeCopilotToolCall(
      'request_mode04_clear_gate',
      JSON.stringify({
        engineRpm: 820,
        ignitionKoeo: true,
        preClearSnapshotCaptured: true,
        permanentDtcsPresent: ['P0420'],
        readinessResetWarningEs: 'Reiniciará monitores de verificación vehicular.'
      }),
      runtime,
      artifacts
    );
    expect(artifacts.mode04GatePayload?.allowedToPromptUser).toBe(false);
    expect(artifacts.mode04GatePayload?.blockReasons).toEqual(['ENGINE_MUST_BE_OFF_RPM_ZERO']);
  });

  it('runs complete multi-turn orchestrator loop with MiniMax Interleaved Thinking and tool execution', async () => {
    expect(buildQuantumMechanicSystemPrompt('es-MX')).toContain('obdAI');

    let turnNumber = 0;
    const seenPayloads: Array<Record<string, unknown>> = [];

    const mockMiniMaxFetch: typeof fetch = async (_url, init) => {
      turnNumber += 1;
      seenPayloads.push(JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>);

      if (turnNumber === 1) {
        return jsonHttpResponse({
          choices: [
            {
              finish_reason: 'tool_calls',
              message: {
                content: null,
                reasoning_content: 'Primero valido física real del motor antes de contestar.',
                tool_calls: [
                  {
                    id: 'call_phys_1',
                    function: {
                      name: 'compute_live_physics_and_audit',
                      arguments: JSON.stringify({
                        engineRpm: 1850,
                        vehicleSpeedKmh: 60,
                        coolantTempC: 92,
                        throttlePositionPct: 0,
                        closedLoopActive: false,
                        pin16Voltage: 12.6,
                        hasSmartAlternatorBms: true
                      })
                    }
                  }
                ]
              }
            }
          ],
          usage: { prompt_tokens: 300, completion_tokens: 55 }
        });
      }

      return jsonHttpResponse({
        choices: [
          {
            finish_reason: 'stop',
            message: {
              content:
                'Vas en desaceleración DFCO (O2 en 0V normal) y tu alternador BMS está en ahorro normal a 12.6V. Todo en orden.'
            }
          }
        ],
        usage: { prompt_tokens: 420, completion_tokens: 38 }
      });
    };

    const session = await runObdAiCopilotOrchestrator({
      provider: 'minimax',
      apiKey: 'sk-minimax-secret-key-9999',
      userPrompt: '¿Por qué bajó el voltaje a 12.6V al soltar el acelerador?',
      telemetryContextJson: { rpm: 1850, pin16V: 12.6 },
      toolRuntime: {
        searchProvider: 'serpapi',
        persistence: { tenantId: '11111111-1111-4111-8111-111111111101' }
      },
      fetchImpl: mockMiniMaxFetch
    });

    expect(session.toolCallsExecuted).toEqual(['compute_live_physics_and_audit']);
    expect(session.answerText).toContain('DFCO');
    expect(session.totalUsage.totalTokens).toBe(813);

    // Confirm Round 2 preserved MiniMax's reasoning_content on the assistant tool_calls message!
    const round2Messages = (seenPayloads[1]?.['messages'] ?? []) as Array<Record<string, unknown>>;
    const assistantMsgInRound2 = round2Messages.find((m) => m['role'] === 'assistant');
    expect(assistantMsgInRound2?.['reasoning_content']).toBe(
      'Primero valido física real del motor antes de contestar.'
    );
  });

  it('covers all remaining branches across Anthropic tool_use/truncation, non-vision strip, Electric/Hybrid VINs, HTTP errors, and custom persistence ports', async () => {
    // 1. Anthropic tool_use + malformed tool input fallback + max_tokens truncation + empty continuation break
    let anthTurn = 0;
    const anthTrunc = await invokeByokLlmTurn({
      provider: 'claude',
      apiKey: 'sk-ant-valid-123456',
      model: 'claude-3-5-haiku',
      messages: [
        {
          role: 'assistant',
          content: null,
          toolCalls: [{ id: 'bad_tc', name: 'search_automotive_web', argumentsJson: '{invalid_json' }]
        },
        { role: 'user', content: 'Explica el sistema EVAP' }
      ],
      fetchImpl: async () => {
        anthTurn += 1;
        if (anthTurn === 1) {
          return jsonHttpResponse({
            stop_reason: 'max_tokens',
            content: [{ type: 'text', text: 'Parte A ' }],
            usage: { input_tokens: 10, output_tokens: 20 }
          });
        }
        return jsonHttpResponse({
          stop_reason: 'max_tokens',
          content: [], // Empty content triggers clean break
          usage: { input_tokens: 15, output_tokens: 0 }
        });
      }
    });
    expect(anthTrunc.content).toBe('Parte A ');
    expect(anthTrunc.continuationSegmentsCount).toBe(1);

    const anthToolUse = await invokeByokLlmTurn({
      provider: 'claude',
      apiKey: 'sk-ant-valid-123456',
      messages: [{ role: 'user', content: 'Lee VIN' }],
      tools: OBDAI_COPILOT_TOOLS,
      fetchImpl: async () =>
        jsonHttpResponse({
          stop_reason: 'tool_use',
          content: [
            { type: 'tool_use', id: 'tu_99', name: 'decode_vin_and_hydrate_dossier', input: { vin: '1HGCM82633A004352' } }
          ],
          usage: { input_tokens: 30, output_tokens: 15 }
        })
    });
    expect(anthToolUse.finishReason).toBe('tool_calls');
    expect(anthToolUse.toolCalls[0]?.name).toBe('decode_vin_and_hydrate_dossier');

    // 2. Non-vision model strips images + OpenAI content_filter / unknown finish reasons
    let nonVisionBody: Record<string, unknown> = {};
    const cfRes = await invokeByokLlmTurn({
      provider: 'deepseek',
      apiKey: 'sk-deepseek-123456',
      model: 'deepseek-chat',
      messages: [
        {
          role: 'user',
          content: 'Texto sin visión',
          images: [{ mediaType: 'image/webp', base64Data: 'V0VCUA==' }]
        }
      ],
      fetchImpl: async (_u, init) => {
        nonVisionBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
        return jsonHttpResponse({
          choices: [{ finish_reason: 'content_filter', message: { content: 'Filtrado' } }]
        });
      }
    });
    expect(cfRes.finishReason).toBe('content_filter');
    expect(typeof ((nonVisionBody['messages'] as Array<Record<string, unknown>>)[0]?.['content'])).toBe('string');

    // 3. Electric, Hybrid, Unknown NHTSA fallback, and HTTP error branches in search-and-vin
    const electricDossier = await decodeVinWithNhtsaAndCache({
      rawVin: '1HGCM82633A004352',
      fetchImpl: async () =>
        jsonHttpResponse({
          Results: [{ Make: 'TESLA', Model: 'Model 3', ModelYear: '2024', FuelTypePrimary: 'Electric', FuelTypeSecondary: '' }]
        })
    });
    expect(electricDossier.ignitionType).toBe('electric');
    expect(electricDossier.aspiration).toBe('electric');
    expect(electricDossier.displacementLiters).toBeNull();
    expect(electricDossier.cylinders).toBeNull();

    const hybridDossier = await decodeVinWithNhtsaAndCache({
      rawVin: '1HGCM82633A004352',
      fetchImpl: async () =>
        jsonHttpResponse({
          Results: [{ Make: 'TOYOTA', Model: 'Prius', ModelYear: 'invalid', FuelTypePrimary: 'Gasoline', FuelTypeSecondary: 'Electric' }]
        })
    });
    expect(hybridDossier.ignitionType).toBe('hybrid');
    expect(hybridDossier.aspiration).toBe('hybrid');
    expect(hybridDossier.modelYear).toBe(2000);

    await expect(
      decodeVinWithNhtsaAndCache({
        rawVin: '1HGCM82633A004352',
        fetchImpl: async () => new Response('Down', { status: 503 })
      })
    ).rejects.toThrow('NHTSA_HTTP_ERROR:503');

    // Serper YouTube mode + Search HTTP errors (serpapi, serper, tavily)
    const serperYt = await executeAutomotiveWebSearch({
      query: 'Bujias Versa',
      searchEngine: 'youtube',
      provider: 'serper',
      apiKey: 'serper_valid_key_1234',
      fetchImpl: async (url) => {
        expect(String(url)).toBe('https://google.serper.dev/videos');
        return jsonHttpResponse({
          videos: [{ title: 'Video Bujias', link: 'https://youtube.com/watch?v=99', snippet: 'Cambio' }]
        });
      }
    });
    expect(serperYt.results[0]?.sourceKind).toBe('optional_video');

    for (const p of ['serpapi', 'serper', 'tavily'] as const) {
      await expect(
        executeAutomotiveWebSearch({
          query: 'Test error',
          provider: p,
          apiKey: 'valid_api_key_123456',
          fetchImpl: async () => new Response('Err', { status: 500 })
        })
      ).rejects.toThrow(`SEARCH_HTTP_ERROR:${p}:500`);
    }

    // 4. All remaining branches in executeCopilotToolCall & runObdAiCopilotOrchestrator
    const artifacts: SideEffectArtifacts = {};
    const minimalRuntime = {
      searchProvider: 'serpapi' as const,
      searchApiKey: '',
      persistence: {
        tenantId: '11111111-1111-4111-8111-111111111101',
        async upsertWizardState(p: {
          wizardId?: string | null;
          dtcCode: string;
          phase: 'phase_1_diagnosis' | 'phase_2_repair' | 'completed_verified';
          currentStepOrder: number;
          confirmedRootCause?: string | null;
          safetyPrecautions?: readonly string[];
          requiredTools?: readonly string[];
          steps?: readonly {
            stepOrder: number;
            title: string;
            instructionNatural: string;
            voiceTtsScript: string;
          }[];
        }) {
          return {
            wizardId: p.wizardId ?? 'db-wiz-1',
            dtcCode: p.dtcCode,
            currentPhase: p.phase,
            currentStepOrder: p.currentStepOrder,
            confirmedRootCause: p.confirmedRootCause ?? null,
            safetyPrecautions: p.safetyPrecautions ?? [],
            requiredTools: p.requiredTools ?? [],
            steps: p.steps ?? []
          };
        }
      },
      fetchImpl: (async () =>
        jsonHttpResponse({
          Results: [{ Make: 'NISSAN', Model: 'Versa', ModelYear: '2020', FuelTypePrimary: 'Gasoline' }]
        })) as typeof fetch
    };

    // decode_vin_and_hydrate_dossier via tool executor
    const vinToolRes = JSON.parse(
      await executeCopilotToolCall(
        'decode_vin_and_hydrate_dossier',
        JSON.stringify({ vin: '1HGCM82633A004352' }),
        minimalRuntime,
        artifacts
      )
    ) as { status: string };
    expect(vinToolRes.status).toBe('ok');
    expect(artifacts.decodedDossier?.make).toBe('NISSAN');

    // Minimal physics without optional MAF/trims/pin16
    const minPhys = JSON.parse(
      await executeCopilotToolCall(
        'compute_live_physics_and_audit',
        JSON.stringify({
          engineRpm: 0,
          vehicleSpeedKmh: 0,
          coolantTempC: 25,
          throttlePositionPct: 0,
          closedLoopActive: false
        }),
        minimalRuntime,
        artifacts
      )
    ) as { physics: { volumetricEfficiencyPct: number | null; chargingPhysics: unknown } };
    expect(minPhys.physics.volumetricEfficiencyPct).toBeNull();
    expect(minPhys.physics.chargingPhysics).toBeNull();

    // Search unavailable when key missing + valid search via tool
    const noKeySearch = await executeCopilotToolCall(
      'search_automotive_web',
      JSON.stringify({ query: 'P0171 Versa' }),
      minimalRuntime,
      artifacts
    );
    expect(noKeySearch).toContain('SEARCH_API_KEY_NOT_CONFIGURED_FOR_TENANT');

    const withKeySearch = await executeCopilotToolCall(
      'search_automotive_web',
      JSON.stringify({
        query: 'P0171 Versa',
        searchEngine: 'youtube',
        canonicalPowertrainSig: 'NISSAN:VERSA:2020',
        dtcCode: 'P0171'
      }),
      {
        ...minimalRuntime,
        searchApiKey: 'serp_valid_123456',
        fetchImpl: async () =>
          jsonHttpResponse({
            video_results: [{ title: 'Video P0171', link: 'https://youtu.be/1', description: 'PCV' }]
          })
      },
      artifacts
    );
    expect(withKeySearch).toContain('optional_video');

    // RAG when searchManualChunks is omitted
    const emptyRag = await executeCopilotToolCall(
      'search_tenant_manuals_rag',
      JSON.stringify({ queryText: 'fusibles' }),
      minimalRuntime,
      artifacts
    );
    expect(emptyRag).toBe('{"status":"ok","matches":[]}');

    // Modal critical urgency + optional video URL
    await executeCopilotToolCall(
      'publish_dtc_explanation_modal',
      JSON.stringify({
        dtcCode: 'P0300',
        plainMeaningEs: 'Misfire severo',
        rootCausesInThisEngineEs: ['Bobina'],
        sensorCorrelationEs: 'Check parpadeando',
        urgency: 'critical_stop_now',
        canKeepDrivingGuidanceEs: 'Oríllate de inmediato',
        optionalReferenceVideoUrl: 'https://youtu.be/opt'
      }),
      minimalRuntime,
      artifacts
    );
    expect(artifacts.latestModalExplanation?.urgency).toBe('critical_stop_now');
    expect(artifacts.latestModalExplanation?.optionalReferenceVideoUrl).toBe('https://youtu.be/opt');

    // Wizard Phase 2 via custom persistence port + voice completion
    await executeCopilotToolCall(
      'manage_two_phase_repair_wizard',
      JSON.stringify({
        wizardId: 'wiz-99',
        dtcCode: 'P0302',
        phase: 'phase_2_repair',
        currentStepOrder: 2,
        confirmedRootCause: 'Bobina cilindro 2 abierta',
        completedVia: 'voice',
        steps: [
          {
            stepOrder: 1,
            title: 'Instalar bobina nueva',
            instructionNatural: 'Coloca bobina nueva y aprieta a 10 Nm',
            voiceTtsScript: 'Instala la bobina nueva',
            safetyWarning: 'Switch apagado'
          }
        ]
      }),
      minimalRuntime,
      artifacts
    );
    expect(artifacts.latestWizardSnapshot?.wizardId).toBe('wiz-99');
    expect(artifacts.latestWizardSnapshot?.currentPhase).toBe('phase_2_repair');

    // Tool execution exception catch
    const errTool = await executeCopilotToolCall(
      'decode_vin_and_hydrate_dossier',
      JSON.stringify({ vin: 'SHORT' }),
      minimalRuntime,
      artifacts
    );
    expect(errTool).toContain('TOOL_EXECUTION_FAILED:INVALID_VIN:INVALID_LENGTH');

    // Orchestrator with conversationHistory, images, custom model, and null telemetry
    const directSession = await runObdAiCopilotOrchestrator({
      provider: 'openai',
      apiKey: 'sk-openai-valid-12345',
      model: 'gpt-4.1-mini',
      conversationHistory: [
        { role: 'system', content: 'Ignored injected system' },
        { role: 'user', content: 'Pregunta previa' },
        { role: 'assistant', content: 'Respuesta previa' }
      ],
      userPrompt: 'Mira esta foto de la bujía',
      telemetryContextJson: null,
      images: [{ mediaType: 'image/jpeg', base64Data: 'QkpH' }],
      toolRuntime: minimalRuntime,
      fetchImpl: async () =>
        jsonHttpResponse({
          choices: [{ finish_reason: 'eos', message: { content: 'Electrodo desgastado.' } }],
          usage: { prompt_tokens: 80, completion_tokens: 20, total_tokens: 100 }
        })
    });
    expect(directSession.answerText).toBe('Electrodo desgastado.');
    expect(directSession.visionSupported).toBe(true);
    expect(directSession.modelUsed).toBe('gpt-4.1-mini');
    expect(directSession.updatedMessages).toHaveLength(4);

    // 5. Precision boundary & exact structure assertions for mutation resistance
    // Uppercase/padded model names in vision & Anthropic ceiling
    expect(supportsVisionForModel('qwen', '  QWEN2.5-VL-72B  ')).toBe(true);
    expect(supportsVisionForModel('deepseek', '  DEEPSEEK-VL2  ')).toBe(true);
    expect(supportsVisionForModel('minimax', '  MINIMAX-VL-01  ')).toBe(true);
    expect(resolveAnthropicMaxOutputCeiling('  CLAUDE-SONNET-4-20250514  ')).toBe(64000);

    // Exact 8-char API key boundary (7 fails, 8 succeeds) + empty images array stays string content
    await expect(
      invokeByokLlmTurn({
        provider: 'openai',
        apiKey: '1234567',
        messages: [{ role: 'user', content: 'Hi' }]
      })
    ).rejects.toThrow('INVALID_BYOK_API_KEY');

    let eightCharBody: Record<string, unknown> = {};
    const eightCharRes = await invokeByokLlmTurn({
      provider: 'gemini',
      apiKey: '12345678',
      model: '   ',
      messages: [
        { role: 'system', content: 'Sys' },
        { role: 'user', content: 'Plain user', images: [] }
      ],
      tools: [],
      fetchImpl: async (_u, init) => {
        eightCharBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
        return jsonHttpResponse({
          choices: [{ finish_reason: 'mystery_reason', message: { content: 'OK' } }]
        });
      }
    });
    expect(eightCharBody['model']).toBe('gemini-2.5-pro');
    expect('tools' in eightCharBody).toBe(false);
    expect((eightCharBody['messages'] as Array<Record<string, unknown>>)[0]).toEqual({
      role: 'system',
      content: 'Sys'
    });
    expect((eightCharBody['messages'] as Array<Record<string, unknown>>)[1]).toEqual({
      role: 'user',
      content: 'Plain user'
    });
    expect(eightCharRes.finishReason).toBe('unknown');

    // OpenAI finish_reason 'tool_calls' & 'max_tokens', Anthropic 'stop_sequence' & 'unknown'
    const tcReasonOnly = await invokeByokLlmTurn({
      provider: 'openai',
      apiKey: '12345678',
      messages: [{ role: 'user', content: 'Hi' }],
      fetchImpl: async () =>
        jsonHttpResponse({ choices: [{ finish_reason: 'tool_calls', message: { content: null } }] })
    });
    expect(tcReasonOnly.finishReason).toBe('tool_calls');

    const anthStopSeq = await invokeByokLlmTurn({
      provider: 'claude',
      apiKey: '12345678',
      messages: [{ role: 'user', content: 'Hi', images: [] }],
      tools: [],
      fetchImpl: async (_u, init) => {
        const b = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
        expect('system' in b).toBe(false);
        expect('tools' in b).toBe(false);
        return jsonHttpResponse({
          stop_reason: 'stop_sequence',
          content: [{ type: 'text', text: 'Done' }]
        });
      }
    });
    expect(anthStopSeq.finishReason).toBe('stop');

    const anthUnknown = await invokeByokLlmTurn({
      provider: 'claude',
      apiKey: '12345678',
      messages: [{ role: 'user', content: 'Hi' }],
      fetchImpl: async () => jsonHttpResponse({ stop_reason: 'pause_turn', content: [] })
    });
    expect(anthUnknown.finishReason).toBe('unknown');
    expect(anthUnknown.content).toBeNull();

    // Search cache hash exact distinctness on engine, powertrain, dtc, and query + 2-char/8-char/maxResults boundaries
    const baseHash = await computeSearchCacheKeyHash({
      searchEngine: 'google',
      canonicalPowertrainSig: 'NISSAN:VERSA:2020',
      dtcCode: 'P0171',
      query: 'fuga vacio'
    });
    const diffSigHash = await computeSearchCacheKeyHash({
      searchEngine: 'google',
      canonicalPowertrainSig: 'HONDA:ACCORD:2003',
      dtcCode: 'P0171',
      query: 'fuga vacio'
    });
    const diffDtcHash = await computeSearchCacheKeyHash({
      searchEngine: 'google',
      canonicalPowertrainSig: 'NISSAN:VERSA:2020',
      dtcCode: 'P0302',
      query: 'fuga vacio'
    });
    const diffEngineHash = await computeSearchCacheKeyHash({
      searchEngine: 'youtube',
      canonicalPowertrainSig: 'NISSAN:VERSA:2020',
      dtcCode: 'P0171',
      query: 'fuga vacio'
    });
    expect(baseHash).not.toBe(diffSigHash);
    expect(baseHash).not.toBe(diffDtcHash);
    expect(baseHash).not.toBe(diffEngineHash);

    // 2-char query + 8-char search key + already containing filetype:pdf + cache slice maxResults=1
    const twoItemsCache: SearchCacheStore = {
      async findValidEntry() {
        return {
          cacheKeyHash: 'h',
          provider: 'serpapi',
          searchEngine: 'google',
          canonicalPowertrainSig: null,
          dtcCode: null,
          normalizedQuery: 'ab',
          resultsPayload: [
            { title: 'A', url: 'https://a.com', snippet: '1', sourceKind: 'web_article' },
            { title: 'B', url: 'https://b.com', snippet: '2', sourceKind: 'web_article' }
          ],
          expiresAtIso: new Date(Date.now() + 60_000).toISOString()
        };
      },
      async saveEntry() {}
    };
    const slicedCached = await executeAutomotiveWebSearch({
      query: 'ab',
      maxResults: 0, // Clamps to 1
      provider: 'serpapi',
      apiKey: 'short', // Not checked on cache hit
      cacheStore: twoItemsCache
    });
    expect(slicedCached.results).toHaveLength(1);

    await expect(
      executeAutomotiveWebSearch({
        query: 'ab',
        provider: 'serpapi',
        apiKey: '1234567' // 7 chars fails
      })
    ).rejects.toThrow('MISSING_SEARCH_API_KEY:serpapi');

    await executeAutomotiveWebSearch({
      query: 'manual versa filetype:pdf',
      searchEngine: 'google_pdf',
      maxResults: 50, // Clamps to 10
      provider: 'serpapi',
      apiKey: '12345678',
      fetchImpl: async (url) => {
        const qParam = new URL(String(url)).searchParams.get('q') ?? '';
        expect(qParam).toBe('manual versa filetype:pdf'); // Not duplicated!
        return jsonHttpResponse({
          organic_results: Array.from({ length: 12 }, (_, i) => ({
            title: `Doc ${i}`,
            link: `https://example.com/${i}.html`,
            snippet: 'Text'
          }))
        });
      }
    }).then((r) => {
      expect(r.results).toHaveLength(10);
      expect(r.results[0]?.sourceKind).toBe('pdf_manual');
    });

    // Non-object JSON args ('[]', 'null'), mixed string arrays, partial trims, maxToolRounds=1 & truncation sum in orchestrator
    await executeCopilotToolCall('publish_dtc_explanation_modal', '[]', minimalRuntime, artifacts);
    expect(artifacts.latestModalExplanation?.urgency).toBe('caution_service_soon');
    expect(artifacts.latestModalExplanation?.rootCausesInThisEngineEs).toEqual([]);

    await executeCopilotToolCall(
      'publish_dtc_explanation_modal',
      JSON.stringify({
        dtcCode: 'P0420',
        plainMeaningEs: 'Cat',
        rootCausesInThisEngineEs: ['Causa 1', 999, null, 'Causa 2'],
        sensorCorrelationEs: 'O2',
        urgency: 'safe_monitor',
        canKeepDrivingGuidanceEs: 'OK'
      }),
      minimalRuntime,
      artifacts
    );
    expect(artifacts.latestModalExplanation?.urgency).toBe('safe_monitor');
    expect(artifacts.latestModalExplanation?.rootCausesInThisEngineEs).toEqual(['Causa 1', 'Causa 2']);

    // Partial fuel trims (3 of 4 provided -> fuelTrimDifferential must remain null)
    const partialTrimOut = JSON.parse(
      await executeCopilotToolCall(
        'compute_live_physics_and_audit',
        JSON.stringify({
          engineRpm: 800,
          vehicleSpeedKmh: 0,
          coolantTempC: 90,
          throttlePositionPct: 3,
          closedLoopActive: true,
          stftBank1IdlePct: 1,
          ltftBank1IdlePct: 2,
          stftBank1Load2500Pct: 3
        }),
        minimalRuntime,
        artifacts
      )
    ) as { physics: { fuelTrimDifferential: unknown } };
    expect(partialTrimOut.physics.fuelTrimDifferential).toBeNull();

    // Orchestrator whitespace model fallback + truncationContinuations accumulation + maxToolRounds=1 cap
    let truncStep = 0;
    const truncOrch = await runObdAiCopilotOrchestrator({
      provider: 'gemini',
      apiKey: '12345678',
      model: '   ',
      images: [],
      userPrompt: 'Explica largo',
      toolRuntime: minimalRuntime,
      fetchImpl: async () => {
        truncStep += 1;
        if (truncStep === 1) {
          return jsonHttpResponse({
            choices: [{ finish_reason: 'max_tokens', message: { content: 'A-' } }],
            usage: { prompt_tokens: 10, completion_tokens: 10 }
          });
        }
        return jsonHttpResponse({
          choices: [{ finish_reason: 'stop', message: { content: 'B' } }],
          usage: { prompt_tokens: 15, completion_tokens: 5 }
        });
      }
    });
    expect(truncOrch.modelUsed).toBe('gemini-2.5-pro');
    expect(truncOrch.answerText).toBe('A-B');
    expect(truncOrch.truncationContinuations).toBe(1);

    const cappedOrch = await runObdAiCopilotOrchestrator({
      provider: 'openai',
      apiKey: '12345678',
      maxToolRounds: 1,
      userPrompt: 'Loop cap test',
      toolRuntime: minimalRuntime,
      fetchImpl: async () =>
        jsonHttpResponse({
          choices: [
            {
              finish_reason: 'tool_calls',
              message: {
                content: null,
                extra_content: { trace: '1' },
                tool_calls: [{ id: 'tc1', function: { name: 'search_tenant_manuals_rag', arguments: '{"queryText":"x"}' } }]
              }
            }
          ]
        })
    });
    expect(cappedOrch.answerText).toBe('');
    expect(cappedOrch.toolCallsExecuted).toEqual(['search_tenant_manuals_rag']);
    expect(cappedOrch.updatedMessages[1]).toEqual({
      role: 'assistant',
      content: null,
      reasoningContent: null,
      extraContent: { trace: '1' },
      toolCalls: [
        {
          id: 'tc1',
          name: 'search_tenant_manuals_rag',
          argumentsJson: '{"queryText":"x"}'
        }
      ]
    });
  });

  it('enforces full deep-equality contracts across HTTP methods, headers, empty fallbacks, TTL math, and tool field mappings', async () => {
    // 1. Exact OpenAI & Anthropic wire payloads (method, content-type, tool_result, assistant blocks)
    const wireSeen: Array<{ method: string; headers: Record<string, string>; body: Record<string, unknown> }> = [];
    await invokeByokLlmTurn({
      provider: 'openai',
      apiKey: '12345678',
      messages: [
        { role: 'user', content: 'U1' },
        {
          role: 'assistant',
          content: null,
          toolCalls: [{ id: 'c1', name: 't1', argumentsJson: '{"a":1}' }]
        },
        { role: 'tool', toolCallId: 'c1', toolName: 't1', content: '{"ok":true}' }
      ],
      fetchImpl: async (_u, init) => {
        wireSeen.push({
          method: String(init?.method),
          headers: (init?.headers ?? {}) as Record<string, string>,
          body: JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>
        });
        return jsonHttpResponse({ choices: [{}] });
      }
    });
    expect(wireSeen[0]?.method).toBe('POST');
    expect(wireSeen[0]?.headers['content-type']).toBe('application/json');
    expect((wireSeen[0]?.body['messages'] as unknown[])[1]).toEqual({
      role: 'assistant',
      content: '',
      tool_calls: [{ id: 'c1', type: 'function', function: { name: 't1', arguments: '{"a":1}' } }]
    });
    expect((wireSeen[0]?.body['messages'] as unknown[])[2]).toEqual({
      role: 'tool',
      tool_call_id: 'c1',
      name: 't1',
      content: '{"ok":true}'
    });

    let anthWire: { method: string; headers: Record<string, string>; body: Record<string, unknown> } | null = null;
    await invokeByokLlmTurn({
      provider: 'claude',
      apiKey: '12345678',
      messages: [
        { role: 'system', content: 'S1' },
        { role: 'system', content: 'S2' },
        { role: 'assistant', content: 'Hello' },
        { role: 'tool', toolCallId: 'tu1', toolName: 't1', content: 'res1' }
      ],
      tools: [{ name: 'fn1', description: 'desc1', parameters: { type: 'object' } }],
      fetchImpl: async (_u, init) => {
        anthWire = {
          method: String(init?.method),
          headers: (init?.headers ?? {}) as Record<string, string>,
          body: JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>
        };
        return jsonHttpResponse({});
      }
    });
    expect(anthWire!.method).toBe('POST');
    expect(anthWire!.headers['content-type']).toBe('application/json');
    expect(anthWire!.body['system']).toBe('S1\n\nS2');
    expect(anthWire!.body['tools']).toEqual([
      { name: 'fn1', description: 'desc1', input_schema: { type: 'object' } }
    ]);
    expect((anthWire!.body['messages'] as unknown[])[1]).toEqual({
      role: 'user',
      content: [{ type: 'tool_result', tool_use_id: 'tu1', content: 'res1' }]
    });

    // 2. Search TTL future timestamp (> +29 days), empty results NOT cached, item filtering, POST methods & headers
    let savedEntry: SearchCacheRecord | null = null;
    const spyCache: SearchCacheStore = {
      async findValidEntry() {
        return null;
      },
      async saveEntry(rec) {
        savedEntry = rec;
      }
    };

    // Empty results should NOT call saveEntry
    await executeAutomotiveWebSearch({
      query: 'sin resultados',
      provider: 'tavily',
      apiKey: '12345678',
      cacheStore: spyCache,
      fetchImpl: async (_u, init) => {
        expect(init?.method).toBe('POST');
        expect((init?.headers as Record<string, string>)['content-type']).toBe('application/json');
        expect(JSON.parse(String(init?.body ?? '{}'))).toEqual({
          api_key: '12345678',
          query: 'sin resultados',
          search_depth: 'basic',
          max_results: 5
        });
        return jsonHttpResponse({
          results: [
            { title: '', url: 'https://missing-title.com' },
            { title: 'Missing URL', url: '' }
          ]
        });
      }
    });
    expect(savedEntry).toBeNull();

    // Valid Serper search verifies body gl/hl/num, filters incomplete rows, and sets expiresAtIso ~30 days ahead
    const beforeMs = Date.now();
    const serperSavedRes = await executeAutomotiveWebSearch({
      query: 'sensor maf sucio',
      provider: 'serper',
      apiKey: '12345678',
      cacheStore: spyCache,
      fetchImpl: async (_u, init) => {
        expect(init?.method).toBe('POST');
        expect((init?.headers as Record<string, string>)['content-type']).toBe('application/json');
        expect(JSON.parse(String(init?.body ?? '{}'))).toEqual({
          q: 'sensor maf sucio',
          gl: 'mx',
          hl: 'es',
          num: 5
        });
        return jsonHttpResponse({
          organic: [
            { title: '', link: 'https://bad.com' },
            { title: 'Guía MAF', link: 'https://good.com/maf' }
          ]
        });
      }
    });
    expect(serperSavedRes.results).toEqual([
      { title: 'Guía MAF', url: 'https://good.com/maf', snippet: '', sourceKind: 'web_article' }
    ]);
    const expMs = Date.parse(savedEntry!.expiresAtIso);
    expect(expMs - beforeMs).toBeGreaterThan(29 * 24 * 3600_000);
    expect(expMs - beforeMs).toBeLessThan(31 * 24 * 3600_000);

    // 3. NHTSA empty Results[0] fallback (UNKNOWN_MAKE not saved to catalog) & exact boundary years/disp/cylinders
    let catalogSaved = false;
    const unknownVinDossier = await decodeVinWithNhtsaAndCache({
      rawVin: '1HGCM82633A004352',
      catalogStore: {
        async findByWmiVds() {
          return null;
        },
        async upsertCatalogDossier() {
          catalogSaved = true;
        }
      },
      fetchImpl: async (_u, init) => {
        expect(init?.method).toBe('GET');
        return jsonHttpResponse({});
      }
    });
    expect(catalogSaved).toBe(false);
    expect(unknownVinDossier).toEqual({
      canonicalSignature: 'UNKNOWN_MAKE:UNKNOWN_MODEL:2000:STD:NA:SPARK_GASOLINE',
      wmiVdsDescriptor: '1HGCM826_3',
      make: 'UNKNOWN_MAKE',
      model: 'UNKNOWN_MODEL',
      modelYear: 2000,
      engineCode: null,
      displacementLiters: null,
      cylinders: null,
      aspiration: 'naturally_aspirated',
      ignitionType: 'spark_gasoline',
      checkDigitValid: true,
      fromCatalogCache: false
    });

    // Boundary NHTSA values: year 1980, disp 20, cyl 1 & 16, out-of-bounds disp 25 & cyl 0/17, turbo substring
    const boundA = await decodeVinWithNhtsaAndCache({
      rawVin: '1HGCM82633A004352',
      fetchImpl: async () =>
        jsonHttpResponse({
          Results: [
            {
              Make: 'VW',
              Model: 'Golf',
              ModelYear: '1980',
              DisplacementL: '20',
              EngineCylinders: '1',
              FuelTypePrimary: 'Compression Ignition',
              Turbo: 'Twin Turbocharged'
            }
          ]
        })
    });
    expect(boundA.modelYear).toBe(1980);
    expect(boundA.displacementLiters).toBe(20);
    expect(boundA.cylinders).toBe(1);
    expect(boundA.ignitionType).toBe('compression_diesel');
    expect(boundA.aspiration).toBe('turbocharged');

    const boundB = await decodeVinWithNhtsaAndCache({
      rawVin: '1HGCM82633A004352',
      fetchImpl: async () =>
        jsonHttpResponse({
          Results: [
            {
              Make: 'BUGATTI',
              Model: 'Chiron',
              ModelYear: '2100',
              DisplacementL: '20.1',
              EngineCylinders: '16',
              FuelTypePrimary: 'Hybrid'
            }
          ]
        })
    });
    expect(boundB.modelYear).toBe(2100);
    expect(boundB.displacementLiters).toBeNull();
    expect(boundB.cylinders).toBe(16);
    expect(boundB.ignitionType).toBe('hybrid');

    const boundOut = await decodeVinWithNhtsaAndCache({
      rawVin: '1HGCM82633A004352',
      fetchImpl: async () =>
        jsonHttpResponse({
          Results: [{ Make: 'X', Model: 'Y', ModelYear: '2101', DisplacementL: '0', EngineCylinders: '17' }]
        })
    });
    expect(boundOut.modelYear).toBe(2000);
    expect(boundOut.displacementLiters).toBeNull();
    expect(boundOut.cylinders).toBeNull();

    // 4. Deep-equal tool output verification on all 7 tools including default empty object '{}'
    const arts: SideEffectArtifacts = {};
    const baseRt = {
      searchProvider: 'serpapi' as const,
      searchApiKey: '   1234567   ', // Trimmed length 7 -> unavailable!
      persistence: { tenantId: 't1' }
    };

    const fullPhys = JSON.parse(
      await executeCopilotToolCall(
        'compute_live_physics_and_audit',
        JSON.stringify({
          engineRpm: 2000,
          vehicleSpeedKmh: 70,
          coolantTempC: 90,
          intakeAirTempC: 25,
          throttlePositionPct: 20,
          mapKpa: 100,
          mafGramsPerSec: 33.3,
          displacementLiters: 2.0,
          closedLoopActive: true,
          fuelCutDecelActive: false,
          stftBank1IdlePct: 2,
          ltftBank1IdlePct: 18,
          stftBank1Load2500Pct: 1,
          ltftBank1Load2500Pct: 3,
          stftBank2IdlePct: -1,
          ltftBank2IdlePct: -4,
          pin16Voltage: 12.6,
          pid42EcuModuleVoltage: 12.5,
          hasSmartAlternatorBms: true,
          sustainedSecondsLowVoltage: 25,
          pid31KmSinceClear: 15,
          incompleteMonitorsCount: 2,
          permanentDtcsCount: 1,
          activeDtcsCount: 1,
          milCheckEngineOn: false
        }),
        baseRt,
        arts
      )
    ) as Record<string, unknown>;

    expect(fullPhys).toEqual({
      status: 'ok',
      physics: {
        operatingRegime: 'closed_loop_cruise',
        volumetricEfficiencyPct: 85.5,
        fuelTrimDifferential: {
          idleTotalTrimB1Pct: 20,
          load2500RpmTotalTrimB1Pct: 4,
          idleToLoadDeltaPct: 16,
          bank1ToBank2DeltaAtIdlePct: 25
        },
        chargingPhysics: {
          harnessVoltageDropVolts: 0.1,
          chargingUnderLoadConfirmedFault: false,
          smartAlternatorNormalEconomyWindow: true
        },
        usedCarAudit: {
          pid31KmSinceClear: 15,
          incompleteMonitorsCount: 2,
          permanentDtcsCount: 1,
          activeDtcsCount: 1,
          milCheckEngineOn: false,
          recentClearSuspected: true,
          hiddenPermanentFaultDetected: true
        }
      }
    });

    // Empty '{}' arguments on modal, wizard, and mode04Gate verify every default fallback
    const emptyModal = JSON.parse(
      await executeCopilotToolCall('publish_dtc_explanation_modal', 'null', baseRt, arts)
    ) as Record<string, unknown>;
    expect(emptyModal).toEqual({
      status: 'ok',
      modal: {
        dtcCode: '',
        plainMeaningEs: '',
        rootCausesInThisEngineEs: [],
        sensorCorrelationEs: '',
        urgency: 'caution_service_soon',
        canKeepDrivingGuidanceEs: '',
        optionalReferenceVideoUrl: null
      }
    });

    const emptyWiz = JSON.parse(
      await executeCopilotToolCall(
        'manage_two_phase_repair_wizard',
        JSON.stringify({ currentStepOrder: -5, steps: [null, {}] }),
        baseRt,
        arts
      )
    ) as Record<string, unknown>;
    expect(emptyWiz).toEqual({
      status: 'ok',
      wizard: {
        wizardId: 'ephemeral-wizard',
        dtcCode: '',
        currentPhase: 'phase_1_diagnosis',
        currentStepOrder: 1,
        confirmedRootCause: null,
        safetyPrecautions: [],
        requiredTools: [],
        steps: [
          {
            stepOrder: 1,
            title: '',
            instructionNatural: '',
            voiceTtsScript: '',
            safetyWarning: null
          }
        ]
      }
    });

    const emptyGate = JSON.parse(
      await executeCopilotToolCall('request_mode04_clear_gate', '{}', baseRt, arts)
    ) as Record<string, unknown>;
    expect(emptyGate).toEqual({
      status: 'ok',
      mode04Gate: {
        allowedToPromptUser: false,
        blockReasons: ['IGNITION_KOEO_REQUIRED', 'PRE_CLEAR_FORENSIC_SNAPSHOT_REQUIRED'],
        engineRpm: 0,
        ignitionKoeo: false,
        permanentDtcsUnremovableByScanner: [],
        readinessResetWarningEs: '',
        requiresExplicitHumanTap: true
      }
    });

    // 5. Exact OpenAI & Anthropic multimodal/tool-schema wire blocks + SerpApi URL params + SHA-256 vector
    let openAiFullBody: Record<string, unknown> = {};
    const eosRes = await invokeByokLlmTurn({
      provider: 'gemini',
      apiKey: '12345678',
      messages: [
        {
          role: 'user',
          content: 'Check hose',
          images: [{ mediaType: 'image/jpeg', base64Data: 'QUJDRA==' }]
        },
        {
          role: 'assistant',
          content: ' Plain assistant without reasoning or tools ',
          toolCalls: []
        },
        {
          role: 'assistant',
          content: '',
          toolCalls: [
            {
              id: 'tc_ext',
              name: 'fnA',
              argumentsJson: '{}',
              extraContent: { google: { thought_signature: 'sig1' } }
            }
          ]
        }
      ],
      tools: [{ name: 'fnA', description: 'dA', parameters: { type: 'object' } }],
      fetchImpl: async (_u, init) => {
        openAiFullBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
        return jsonHttpResponse({ choices: [{ finish_reason: 'eos', message: { content: 'Done' } }] });
      }
    });
    expect(eosRes.finishReason).toBe('stop');
    expect(openAiFullBody['tools']).toEqual([
      {
        type: 'function',
        function: { name: 'fnA', description: 'dA', parameters: { type: 'object' } }
      }
    ]);
    const oaMsgs = openAiFullBody['messages'] as Array<Record<string, unknown>>;
    expect(oaMsgs[0]).toEqual({
      role: 'user',
      content: [
        { type: 'text', text: 'Check hose' },
        { type: 'image_url', image_url: { url: 'data:image/jpeg;base64,QUJDRA==' } }
      ]
    });
    expect(oaMsgs[1]).toEqual({
      role: 'assistant',
      content: ' Plain assistant without reasoning or tools '
    });
    expect(oaMsgs[2]).toEqual({
      role: 'assistant',
      content: '',
      tool_calls: [
        {
          id: 'tc_ext',
          type: 'function',
          function: { name: 'fnA', arguments: '{}' },
          extra_content: { google: { thought_signature: 'sig1' } }
        }
      ]
    });

    // Anthropic exact multimodal image block + tool_use block + stop_reason 'tool_use' without blocks
    let anthFullBody: Record<string, unknown> = {};
    const anthEmptyToolStop = await invokeByokLlmTurn({
      provider: 'claude',
      apiKey: '12345678',
      messages: [
        {
          role: 'user',
          content: 'Motor img',
          images: [{ mediaType: 'image/png', base64Data: 'UE5H' }]
        },
        {
          role: 'assistant',
          content: '',
          toolCalls: [{ id: 'tu_x', name: 'fnA', argumentsJson: '{"x":9}' }]
        }
      ],
      fetchImpl: async (_u, init) => {
        anthFullBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
        return jsonHttpResponse({ stop_reason: 'tool_use', content: [] });
      }
    });
    expect(anthEmptyToolStop.finishReason).toBe('tool_calls');
    expect(anthFullBody['messages']).toEqual([
      {
        role: 'user',
        content: [
          { type: 'image', source: { type: 'base64', media_type: 'image/png', data: 'UE5H' } },
          { type: 'text', text: 'Motor img' }
        ]
      },
      {
        role: 'assistant',
        content: [{ type: 'tool_use', id: 'tu_x', name: 'fnA', input: { x: 9 } }]
      }
    ]);

    // Known SHA-256 test vector for 'v1|google|NISSAN|P0171|a b' (verifies \r collapse & uppercase normalization)
    const crlfHash = await computeSearchCacheKeyHash({
      searchEngine: 'google',
      canonicalPowertrainSig: 'nissan',
      dtcCode: 'p0171',
      query: 'a\r\nb'
    });
    const expectedVectorBytes = new TextEncoder().encode('v1|google|NISSAN|P0171|a b');
    const expectedBuf = await crypto.subtle.digest('SHA-256', expectedVectorBytes);
    const expectedHex = Array.from(new Uint8Array(expectedBuf))
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('');
    expect(crlfHash).toBe(expectedHex);

    // SerpApi exact URL searchParams on 'google' (with uppercase .PDF link & missing snippet) and 'youtube' (missing description)
    const serpGoogleCheck = await executeAutomotiveWebSearch({
      query: '  diagrama   fusibles  ',
      searchEngine: 'google',
      provider: 'serpapi',
      apiKey: '  12345678  ',
      fetchImpl: async (rawUrl, init) => {
        expect(init?.method).toBe('GET');
        const u = new URL(String(rawUrl));
        expect(u.searchParams.get('engine')).toBe('google');
        expect(u.searchParams.get('q')).toBe('diagrama   fusibles');
        expect(u.searchParams.get('hl')).toBe('es');
        expect(u.searchParams.get('gl')).toBe('mx');
        expect(u.searchParams.get('api_key')).toBe('12345678');
        return jsonHttpResponse({
          organic_results: [
            { title: 'Manual PDF Upper', link: 'https://nissan.mx/FUSIBLES.PDF' },
            { title: 'Foro Web', link: 'https://foro.mx/fusibles' }
          ]
        });
      }
    });
    expect(serpGoogleCheck.results).toEqual([
      { title: 'Manual PDF Upper', url: 'https://nissan.mx/FUSIBLES.PDF', snippet: '', sourceKind: 'pdf_manual' },
      { title: 'Foro Web', url: 'https://foro.mx/fusibles', snippet: '', sourceKind: 'web_article' }
    ]);

    const serpYtMissingDesc = await executeAutomotiveWebSearch({
      query: 'video bobina',
      searchEngine: 'youtube',
      provider: 'serpapi',
      apiKey: '12345678',
      fetchImpl: async (rawUrl) => {
        const u = new URL(String(rawUrl));
        expect(u.searchParams.get('engine')).toBe('youtube');
        expect(u.searchParams.get('search_query')).toBe('video bobina');
        return jsonHttpResponse({
          video_results: [{ title: 'Bobina Test', link: 'https://youtu.be/xyz' }]
        });
      }
    });
    expect(serpYtMissingDesc.results).toEqual([
      { title: 'Bobina Test', url: 'https://youtu.be/xyz', snippet: '', sourceKind: 'optional_video' }
    ]);
  });
});
