import {
  buildCanonicalPowertrainSignature,
  inspectVin,
  type IgnitionType
} from '../../obd-core/src/vin-signature.js';

export type SearchProviderId = 'serpapi' | 'serper' | 'tavily';
export type SearchEngineMode = 'google' | 'google_pdf' | 'youtube';

export interface NormalizedSearchResult {
  readonly title: string;
  readonly url: string;
  readonly snippet: string;
  readonly sourceKind: 'web_article' | 'pdf_manual' | 'optional_video';
}

export interface SearchCacheRecord {
  readonly cacheKeyHash: string;
  readonly provider: SearchProviderId;
  readonly searchEngine: SearchEngineMode;
  readonly canonicalPowertrainSig: string | null;
  readonly dtcCode: string | null;
  readonly normalizedQuery: string;
  readonly resultsPayload: readonly NormalizedSearchResult[];
  readonly expiresAtIso: string;
}

export interface SearchCacheStore {
  findValidEntry(cacheKeyHash: string, nowIso: string): Promise<SearchCacheRecord | null>;
  saveEntry(record: SearchCacheRecord): Promise<void>;
}

export interface AutomotiveSearchRequest {
  readonly query: string;
  readonly searchEngine?: SearchEngineMode;
  readonly canonicalPowertrainSig?: string | null;
  readonly dtcCode?: string | null;
  readonly maxResults?: number;
  readonly provider: SearchProviderId;
  readonly apiKey: string;
  readonly cacheStore?: SearchCacheStore;
  readonly cacheTtlHours?: number;
  readonly fetchImpl?: typeof fetch;
}

export interface AutomotiveSearchResponse {
  readonly fromCache: boolean;
  readonly provider: SearchProviderId;
  readonly searchEngine: SearchEngineMode;
  readonly cacheKeyHash: string;
  readonly results: readonly NormalizedSearchResult[];
}

export function normalizeQueryWhitespace(raw: string): string {
  const trimmed = raw.trim().toLowerCase();
  let out = '';
  let prevSpace = false;
  for (let i = 0; i < trimmed.length; i += 1) {
    const ch = trimmed.charAt(i);
    const isSpace = ch === ' ' || ch === '\t' || ch === '\n' || ch === '\r';
    if (isSpace) {
      if (!prevSpace) {
        out += ' ';
        prevSpace = true;
      }
    } else {
      out += ch;
      prevSpace = false;
    }
  }
  return out;
}

export async function computeSearchCacheKeyHash(params: {
  readonly provider?: SearchProviderId;
  readonly searchEngine: SearchEngineMode;
  readonly canonicalPowertrainSig?: string | null;
  readonly dtcCode?: string | null;
  readonly query: string;
}): Promise<string> {
  const normQuery = normalizeQueryWhitespace(params.query);
  const sig = (params.canonicalPowertrainSig ?? '').trim().toUpperCase();
  const dtc = (params.dtcCode ?? '').trim().toUpperCase();
  // Provider-agnostic key so migrating SerpApi -> Serper.dev reuses existing Supabase cache!
  const canonicalKey = `v1|${params.searchEngine}|${sig}|${dtc}|${normQuery}`;
  const bytes = new TextEncoder().encode(canonicalKey);
  const digest = await crypto.subtle.digest('SHA-256', bytes);
  const view = new Uint8Array(digest);
  let hex = '';
  for (let i = 0; i < view.length; i += 1) {
    hex += (view[i] ?? 0).toString(16).padStart(2, '0');
  }
  return hex;
}

export async function executeAutomotiveWebSearch(
  req: AutomotiveSearchRequest
): Promise<AutomotiveSearchResponse> {
  const cleanQuery = req.query.trim();
  if (cleanQuery.length < 2) {
    throw new Error('EMPTY_SEARCH_QUERY');
  }

  const engine: SearchEngineMode = req.searchEngine ?? 'google';
  const maxResults = Math.min(Math.max(req.maxResults ?? 5, 1), 10);
  const normalizedQuery = normalizeQueryWhitespace(cleanQuery);

  const cacheKeyHash = await computeSearchCacheKeyHash({
    searchEngine: engine,
    canonicalPowertrainSig: req.canonicalPowertrainSig ?? null,
    dtcCode: req.dtcCode ?? null,
    query: cleanQuery
  });

  const nowIso = new Date().toISOString();
  if (req.cacheStore) {
    const cached = await req.cacheStore.findValidEntry(cacheKeyHash, nowIso);
    if (cached) {
      return {
        fromCache: true,
        provider: cached.provider,
        searchEngine: engine,
        cacheKeyHash,
        results: cached.resultsPayload.slice(0, maxResults)
      };
    }
  }

  const cleanKey = req.apiKey.trim();
  if (cleanKey.length < 8) {
    throw new Error(`MISSING_SEARCH_API_KEY:${req.provider}`);
  }

  const fetchFn = req.fetchImpl ?? fetch;
  const effectiveQuery =
    engine === 'google_pdf' && !normalizedQuery.includes('filetype:pdf')
      ? `${cleanQuery} filetype:pdf`
      : cleanQuery;

  let results: NormalizedSearchResult[] = [];

  if (req.provider === 'serpapi') {
    const url = new URL('https://serpapi.com/search.json');
    if (engine === 'youtube') {
      url.searchParams.set('engine', 'youtube');
      url.searchParams.set('search_query', effectiveQuery);
    } else {
      url.searchParams.set('engine', 'google');
      url.searchParams.set('q', effectiveQuery);
      url.searchParams.set('hl', 'es');
      url.searchParams.set('gl', 'mx');
    }
    url.searchParams.set('api_key', cleanKey);

    const resp = await fetchFn(url.toString(), { method: 'GET' });
    if (!resp.ok) {
      throw new Error(`SEARCH_HTTP_ERROR:serpapi:${resp.status}`);
    }

    const body = (await resp.json()) as {
      organic_results?: Array<{ title?: string; link?: string; snippet?: string }>;
      video_results?: Array<{ title?: string; link?: string; description?: string }>;
    };

    if (engine === 'youtube') {
      results = (body.video_results ?? [])
        .filter((v) => Boolean(v.title && v.link))
        .slice(0, maxResults)
        .map((v) => ({
          title: v.title ?? '',
          url: v.link ?? '',
          snippet: v.description ?? '',
          sourceKind: 'optional_video' as const
        }));
    } else {
      results = (body.organic_results ?? [])
        .filter((r) => Boolean(r.title && r.link))
        .slice(0, maxResults)
        .map((r) => ({
          title: r.title ?? '',
          url: r.link ?? '',
          snippet: r.snippet ?? '',
          sourceKind:
            engine === 'google_pdf' || (r.link ?? '').toLowerCase().endsWith('.pdf')
              ? ('pdf_manual' as const)
              : ('web_article' as const)
        }));
    }
  } else if (req.provider === 'serper') {
    const endpoint =
      engine === 'youtube'
        ? 'https://google.serper.dev/videos'
        : 'https://google.serper.dev/search';

    const resp = await fetchFn(endpoint, {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        'x-api-key': cleanKey
      },
      body: JSON.stringify({
        q: effectiveQuery,
        gl: 'mx',
        hl: 'es',
        num: maxResults
      })
    });
    if (!resp.ok) {
      throw new Error(`SEARCH_HTTP_ERROR:serper:${resp.status}`);
    }

    const body = (await resp.json()) as {
      organic?: Array<{ title?: string; link?: string; snippet?: string }>;
      videos?: Array<{ title?: string; link?: string; snippet?: string }>;
    };

    const rawItems = engine === 'youtube' ? body.videos ?? [] : body.organic ?? [];
    results = rawItems
      .filter((r) => Boolean(r.title && r.link))
      .slice(0, maxResults)
      .map((r) => ({
        title: r.title ?? '',
        url: r.link ?? '',
        snippet: r.snippet ?? '',
        sourceKind:
          engine === 'youtube'
            ? ('optional_video' as const)
            : engine === 'google_pdf' || (r.link ?? '').toLowerCase().endsWith('.pdf')
              ? ('pdf_manual' as const)
              : ('web_article' as const)
      }));
  } else {
    // Tavily clean-content AI search adapter
    const resp = await fetchFn('https://api.tavily.com/search', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({
        api_key: cleanKey,
        query: effectiveQuery,
        search_depth: 'basic',
        max_results: maxResults
      })
    });
    if (!resp.ok) {
      throw new Error(`SEARCH_HTTP_ERROR:tavily:${resp.status}`);
    }

    const body = (await resp.json()) as {
      results?: Array<{ title?: string; url?: string; content?: string }>;
    };

    results = (body.results ?? [])
      .filter((r) => Boolean(r.title && r.url))
      .slice(0, maxResults)
      .map((r) => ({
        title: r.title ?? '',
        url: r.url ?? '',
        snippet: r.content ?? '',
        sourceKind: (r.url ?? '').toLowerCase().endsWith('.pdf')
          ? ('pdf_manual' as const)
          : ('web_article' as const)
      }));
  }

  if (req.cacheStore && results.length > 0) {
    const ttlHours = req.cacheTtlHours ?? 24 * 30;
    const expiresAtIso = new Date(Date.now() + ttlHours * 3600_000).toISOString();
    await req.cacheStore.saveEntry({
      cacheKeyHash,
      provider: req.provider,
      searchEngine: engine,
      canonicalPowertrainSig: req.canonicalPowertrainSig ?? null,
      dtcCode: req.dtcCode ?? null,
      normalizedQuery,
      resultsPayload: results,
      expiresAtIso
    });
  }

  return {
    fromCache: false,
    provider: req.provider,
    searchEngine: engine,
    cacheKeyHash,
    results
  };
}

// ----------------------------------------------------------------------------
// Live NHTSA vPIC VIN Decoder + Shared Anonymized Powertrain Catalog Hydration
// ----------------------------------------------------------------------------

export interface DecodedPowertrainDossier {
  readonly canonicalSignature: string;
  readonly wmiVdsDescriptor: string;
  readonly make: string;
  readonly model: string;
  readonly modelYear: number;
  readonly engineCode: string | null;
  readonly displacementLiters: number | null;
  readonly cylinders: number | null;
  readonly aspiration: 'naturally_aspirated' | 'turbocharged' | 'hybrid' | 'electric';
  readonly ignitionType: IgnitionType;
  readonly checkDigitValid: boolean;
  readonly fromCatalogCache: boolean;
}

export interface PowertrainCatalogStore {
  findByWmiVds(wmiVdsDescriptor: string): Promise<Omit<DecodedPowertrainDossier, 'checkDigitValid' | 'fromCatalogCache'> | null>;
  upsertCatalogDossier(dossier: Omit<DecodedPowertrainDossier, 'checkDigitValid' | 'fromCatalogCache'>): Promise<void>;
}

function mapNhtsaFuelToIgnition(primaryFuel: string, secondaryFuel: string): IgnitionType {
  const p = primaryFuel.toLowerCase();
  const s = secondaryFuel.toLowerCase();
  if (p.includes('electric') && !s.includes('gasoline') && p === 'electric') {
    return 'electric';
  }
  if (p.includes('electric') || s.includes('electric') || p.includes('hybrid')) {
    return 'hybrid';
  }
  if (p.includes('diesel') || p.includes('compression')) {
    return 'compression_diesel';
  }
  return 'spark_gasoline';
}

export async function decodeVinWithNhtsaAndCache(params: {
  readonly rawVin: string;
  readonly catalogStore?: PowertrainCatalogStore;
  readonly fetchImpl?: typeof fetch;
}): Promise<DecodedPowertrainDossier> {
  const vinCheck = inspectVin(params.rawVin);
  if (!vinCheck.isValid || !vinCheck.normalizedVin || !vinCheck.wmiVdsDescriptor) {
    throw new Error(`INVALID_VIN:${vinCheck.reasonCode}`);
  }

  if (params.catalogStore) {
    const cached = await params.catalogStore.findByWmiVds(vinCheck.wmiVdsDescriptor);
    if (cached) {
      return {
        ...cached,
        checkDigitValid: vinCheck.checkDigitValid,
        fromCatalogCache: true
      };
    }
  }

  const fetchFn = params.fetchImpl ?? fetch;
  const nhtsaUrl = `https://vpic.nhtsa.dot.gov/api/vehicles/DecodeVinValuesExtended/${encodeURIComponent(
    vinCheck.normalizedVin
  )}?format=json`;

  const resp = await fetchFn(nhtsaUrl, { method: 'GET' });
  if (!resp.ok) {
    throw new Error(`NHTSA_HTTP_ERROR:${resp.status}`);
  }

  const payload = (await resp.json()) as {
    Results?: Array<Record<string, string | undefined>>;
  };

  const row = payload.Results?.[0] ?? {};
  const make = (row['Make'] ?? '').trim() || 'UNKNOWN_MAKE';
  const model = (row['Model'] ?? '').trim() || 'UNKNOWN_MODEL';
  const parsedYear = Number.parseInt((row['ModelYear'] ?? '').trim(), 10);
  const modelYear =
    Number.isInteger(parsedYear) && parsedYear >= 1980 && parsedYear <= 2100
      ? parsedYear
      : 2000;

  const engineCodeRaw = (row['EngineModel'] ?? '').trim();
  const engineCode = engineCodeRaw.length > 0 ? engineCodeRaw : null;

  const parsedDisp = Number.parseFloat((row['DisplacementL'] ?? '').trim());
  const displacementLiters =
    Number.isFinite(parsedDisp) && parsedDisp > 0 && parsedDisp <= 20
      ? Math.round(parsedDisp * 100) / 100
      : null;

  const parsedCyl = Number.parseInt((row['EngineCylinders'] ?? '').trim(), 10);
  const cylinders =
    Number.isInteger(parsedCyl) && parsedCyl >= 1 && parsedCyl <= 16 ? parsedCyl : null;

  const ignitionType = mapNhtsaFuelToIgnition(
    row['FuelTypePrimary'] ?? '',
    row['FuelTypeSecondary'] ?? ''
  );

  const turboFlag = (row['Turbo'] ?? '').trim().toLowerCase();
  const aspiration: DecodedPowertrainDossier['aspiration'] =
    ignitionType === 'electric'
      ? 'electric'
      : ignitionType === 'hybrid'
        ? 'hybrid'
        : turboFlag === 'yes' || turboFlag.includes('turbo')
          ? 'turbocharged'
          : 'naturally_aspirated';

  const canonicalSignature = buildCanonicalPowertrainSignature({
    make,
    model,
    modelYear,
    engineCode,
    displacementLiters,
    ignitionType
  });

  const baseDossier: Omit<DecodedPowertrainDossier, 'checkDigitValid' | 'fromCatalogCache'> = {
    canonicalSignature,
    wmiVdsDescriptor: vinCheck.wmiVdsDescriptor,
    make,
    model,
    modelYear,
    engineCode,
    displacementLiters,
    cylinders,
    aspiration,
    ignitionType
  };

  if (params.catalogStore && make !== 'UNKNOWN_MAKE') {
    await params.catalogStore.upsertCatalogDossier(baseDossier);
  }

  return {
    ...baseDossier,
    checkDigitValid: vinCheck.checkDigitValid,
    fromCatalogCache: false
  };
}
