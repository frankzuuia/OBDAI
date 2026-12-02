import {
  classifyEngineOperatingRegime,
  computeFuelTrimDifferential,
  computeVolumetricEfficiencyPct,
  evaluateChargingSystemPhysics,
  evaluateUsedCarAuditVector,
  validateMode04ClearSafetyGate,
  type UrgencyLevelLiteral
} from './obd-core-bridge.ts';
import {
  decodeVinWithNhtsaAndCache,
  executeAutomotiveWebSearch,
  type DecodedPowertrainDossier,
  type PowertrainCatalogStore,
  type SearchCacheStore,
  type SearchEngineMode,
  type SearchProviderId
} from './search-and-vin.ts';

export { OBDAI_COPILOT_TOOLS } from './copilot-catalog.ts';

export interface RagChunkMatch {
  readonly chunkId: string;
  readonly manualTitle: string;
  readonly pageNumber: number | null;
  readonly sectionHeading: string | null;
  readonly content: string;
  readonly similarity: number;
}

export interface DtcExplanationModalPayload {
  readonly dtcCode: string;
  readonly plainMeaningEs: string;
  readonly rootCausesInThisEngineEs: readonly string[];
  readonly sensorCorrelationEs: string;
  readonly urgency: UrgencyLevelLiteral;
  readonly canKeepDrivingGuidanceEs: string;
  readonly optionalReferenceVideoUrl?: string | null;
}

export interface WizardStepInput {
  readonly stepOrder: number;
  readonly title: string;
  readonly instructionNatural: string;
  readonly voiceTtsScript: string;
  readonly safetyWarning?: string | null;
  readonly expectedSensorCheck?: Readonly<Record<string, unknown>> | null;
}

export interface WizardStateSnapshot {
  readonly wizardId: string;
  readonly dtcCode: string;
  readonly currentPhase: 'phase_1_diagnosis' | 'phase_2_repair' | 'completed_verified';
  readonly currentStepOrder: number;
  readonly confirmedRootCause: string | null;
  readonly safetyPrecautions: readonly string[];
  readonly requiredTools: readonly string[];
  readonly steps: readonly WizardStepInput[];
}

export interface Mode04ConfirmationGatePayload {
  readonly allowedToPromptUser: boolean;
  readonly blockReasons: readonly string[];
  readonly engineRpm: number;
  readonly ignitionKoeo: boolean;
  readonly permanentDtcsUnremovableByScanner: readonly string[];
  readonly readinessResetWarningEs: string;
  readonly requiresExplicitHumanTap: true;
}

export interface CopilotPersistencePort {
  readonly tenantId: string;
  readonly vehicleId?: string | null;
  readonly catalogStore?: PowertrainCatalogStore;
  readonly searchCacheStore?: SearchCacheStore;
  searchManualChunks?(queryText: string, matchCount: number): Promise<readonly RagChunkMatch[]>;
  saveDtcModalExplanation?(
    detectedDtcId: string | null,
    modal: DtcExplanationModalPayload
  ): Promise<void>;
  upsertWizardState?(params: {
    wizardId?: string | null;
    dtcCode: string;
    phase: 'phase_1_diagnosis' | 'phase_2_repair' | 'completed_verified';
    currentStepOrder: number;
    confirmedRootCause?: string | null;
    safetyPrecautions?: readonly string[];
    requiredTools?: readonly string[];
    steps?: readonly WizardStepInput[];
    completedVia?: 'touch' | 'voice' | 'auto_telemetry' | null;
  }): Promise<WizardStateSnapshot>;
}

export interface ToolExecutionRuntimeConfig {
  readonly persistence: CopilotPersistencePort;
  readonly searchProvider: SearchProviderId;
  readonly searchApiKey?: string | null;
  readonly fetchImpl?: typeof fetch;
}

export interface SideEffectArtifacts {
  decodedDossier?: DecodedPowertrainDossier;
  latestModalExplanation?: DtcExplanationModalPayload;
  latestWizardSnapshot?: WizardStateSnapshot;
  mode04GatePayload?: Mode04ConfirmationGatePayload;
  latestPhysicsVector?: Readonly<Record<string, unknown>>;
}

function asNum(v: unknown, fallback: number): number {
  return typeof v === 'number' && Number.isFinite(v) ? v : fallback;
}

function asOptNum(v: unknown): number | null {
  return typeof v === 'number' && Number.isFinite(v) ? v : null;
}

function asBool(v: unknown, fallback: boolean): boolean {
  return typeof v === 'boolean' ? v : fallback;
}

function asStrArray(v: unknown): string[] {
  if (!Array.isArray(v)) return [];
  return v.filter((item): item is string => typeof item === 'string');
}

export async function executeCopilotToolCall(
  toolName: string,
  rawArgsJson: string,
  runtime: ToolExecutionRuntimeConfig,
  artifactsOut: SideEffectArtifacts
): Promise<string> {
  let args: Record<string, unknown> = {};
  try {
    const parsed: unknown = JSON.parse(rawArgsJson);
    if (parsed !== null && typeof parsed === 'object' && !Array.isArray(parsed)) {
      args = parsed as Record<string, unknown>;
    }
  } catch {
    return JSON.stringify({ error: 'MALFORMED_TOOL_JSON_ARGUMENTS' });
  }

  try {
    switch (toolName) {
      case 'decode_vin_and_hydrate_dossier': {
        const dossier = await decodeVinWithNhtsaAndCache({
          rawVin: String(args['vin'] ?? ''),
          catalogStore: runtime.persistence.catalogStore,
          fetchImpl: runtime.fetchImpl
        });
        artifactsOut.decodedDossier = dossier;
        return JSON.stringify({ status: 'ok', dossier });
      }

      case 'compute_live_physics_and_audit': {
        const engineRpm = asNum(args['engineRpm'], 0);
        const vehicleSpeedKmh = asNum(args['vehicleSpeedKmh'], 0);
        const coolantTempC = asNum(args['coolantTempC'], 25);
        const throttlePositionPct = asNum(args['throttlePositionPct'], 0);
        const closedLoopActive = asBool(args['closedLoopActive'], false);

        const operatingRegime = classifyEngineOperatingRegime({
          engineRpm,
          throttlePositionPct,
          coolantTempC,
          vehicleSpeedKmh,
          closedLoopActive,
          fuelCutDecelActive: asBool(args['fuelCutDecelActive'], false)
        });

        const maf = asOptNum(args['mafGramsPerSec']);
        const map = asOptNum(args['mapKpa']);
        const iat = asOptNum(args['intakeAirTempC']);
        const disp = asOptNum(args['displacementLiters']);

        const volumetricEfficiencyPct =
          maf !== null && map !== null && iat !== null && disp !== null
            ? computeVolumetricEfficiencyPct({
                mafGramsPerSec: maf,
                mapKpa: map,
                intakeAirTempC: iat,
                engineRpm,
                displacementLiters: disp
              })
            : null;

        const idleStft = asOptNum(args['stftBank1IdlePct']);
        const idleLtft = asOptNum(args['ltftBank1IdlePct']);
        const loadStft = asOptNum(args['stftBank1Load2500Pct']);
        const loadLtft = asOptNum(args['ltftBank1Load2500Pct']);

        const fuelTrimDifferential =
          idleStft !== null && idleLtft !== null && loadStft !== null && loadLtft !== null
            ? computeFuelTrimDifferential(
                {
                  stftBank1Pct: idleStft,
                  ltftBank1Pct: idleLtft,
                  stftBank2Pct: asOptNum(args['stftBank2IdlePct']),
                  ltftBank2Pct: asOptNum(args['ltftBank2IdlePct'])
                },
                {
                  stftBank1Pct: loadStft,
                  ltftBank1Pct: loadLtft
                }
              )
            : null;

        const pin16 = asOptNum(args['pin16Voltage']);
        const chargingPhysics =
          pin16 !== null
            ? evaluateChargingSystemPhysics({
                engineRpm,
                pin16Voltage: pin16,
                pid42EcuModuleVoltage: asOptNum(args['pid42EcuModuleVoltage']),
                hasSmartAlternatorBms: asBool(args['hasSmartAlternatorBms'], false),
                sustainedSecondsBelowThreshold: asNum(args['sustainedSecondsLowVoltage'], 0)
              })
            : null;

        const usedCarAudit = evaluateUsedCarAuditVector({
          pid31KmSinceClear: asOptNum(args['pid31KmSinceClear']),
          incompleteMonitorsCount: asNum(args['incompleteMonitorsCount'], 0),
          permanentDtcsCount: asNum(args['permanentDtcsCount'], 0),
          activeDtcsCount: asNum(args['activeDtcsCount'], 0),
          milCheckEngineOn: asBool(args['milCheckEngineOn'], false)
        });

        const physicsVector = {
          operatingRegime,
          volumetricEfficiencyPct,
          fuelTrimDifferential,
          chargingPhysics,
          usedCarAudit
        };
        artifactsOut.latestPhysicsVector = physicsVector;
        return JSON.stringify({ status: 'ok', physics: physicsVector });
      }

      case 'search_automotive_web': {
        const searchKey = (runtime.searchApiKey ?? '').trim();
        if (searchKey.length < 8) {
          return JSON.stringify({
            status: 'unavailable',
            reason: 'SEARCH_API_KEY_NOT_CONFIGURED_FOR_TENANT'
          });
        }
        const rawEngine = String(args['searchEngine'] ?? 'google');
        const searchEngine: SearchEngineMode =
          rawEngine === 'google_pdf' || rawEngine === 'youtube' ? rawEngine : 'google';

        const searchRes = await executeAutomotiveWebSearch({
          query: String(args['query'] ?? ''),
          searchEngine,
          canonicalPowertrainSig:
            typeof args['canonicalPowertrainSig'] === 'string'
              ? args['canonicalPowertrainSig']
              : null,
          dtcCode: typeof args['dtcCode'] === 'string' ? args['dtcCode'] : null,
          maxResults: asNum(args['maxResults'], 5),
          provider: runtime.searchProvider,
          apiKey: searchKey,
          cacheStore: runtime.persistence.searchCacheStore,
          fetchImpl: runtime.fetchImpl
        });
        return JSON.stringify({ status: 'ok', ...searchRes });
      }

      case 'search_tenant_manuals_rag': {
        if (!runtime.persistence.searchManualChunks) {
          return JSON.stringify({ status: 'ok', matches: [] });
        }
        const matches = await runtime.persistence.searchManualChunks(
          String(args['queryText'] ?? ''),
          asNum(args['matchCount'], 5)
        );
        return JSON.stringify({ status: 'ok', matches });
      }

      case 'publish_dtc_explanation_modal': {
        const rawUrgency = String(args['urgency'] ?? 'caution_service_soon');
        const urgency: UrgencyLevelLiteral =
          rawUrgency === 'safe_monitor' ||
          rawUrgency === 'high_limit_load' ||
          rawUrgency === 'critical_stop_now'
            ? rawUrgency
            : 'caution_service_soon';

        const modal: DtcExplanationModalPayload = {
          dtcCode: String(args['dtcCode'] ?? ''),
          plainMeaningEs: String(args['plainMeaningEs'] ?? ''),
          rootCausesInThisEngineEs: asStrArray(args['rootCausesInThisEngineEs']),
          sensorCorrelationEs: String(args['sensorCorrelationEs'] ?? ''),
          urgency,
          canKeepDrivingGuidanceEs: String(args['canKeepDrivingGuidanceEs'] ?? ''),
          optionalReferenceVideoUrl:
            typeof args['optionalReferenceVideoUrl'] === 'string'
              ? args['optionalReferenceVideoUrl']
              : null
        };

        if (runtime.persistence.saveDtcModalExplanation) {
          const dtcId = typeof args['detectedDtcId'] === 'string' ? args['detectedDtcId'] : null;
          await runtime.persistence.saveDtcModalExplanation(dtcId, modal);
        }
        artifactsOut.latestModalExplanation = modal;
        return JSON.stringify({ status: 'ok', modal });
      }

      case 'manage_two_phase_repair_wizard': {
        const rawPhase = String(args['phase'] ?? 'phase_1_diagnosis');
        const phase: WizardStateSnapshot['currentPhase'] =
          rawPhase === 'phase_2_repair' || rawPhase === 'completed_verified'
            ? rawPhase
            : 'phase_1_diagnosis';

        const rawSteps = Array.isArray(args['steps']) ? args['steps'] : [];
        const steps: WizardStepInput[] = rawSteps
          .filter((s): s is Record<string, unknown> => Boolean(s && typeof s === 'object'))
          .map((s, idx) => ({
            stepOrder: asNum(s['stepOrder'], idx + 1),
            title: String(s['title'] ?? ''),
            instructionNatural: String(s['instructionNatural'] ?? ''),
            voiceTtsScript: String(s['voiceTtsScript'] ?? ''),
            safetyWarning: typeof s['safetyWarning'] === 'string' ? s['safetyWarning'] : null
          }));

        const rawVia = args['completedVia'];
        const completedVia =
          rawVia === 'touch' || rawVia === 'voice' || rawVia === 'auto_telemetry'
            ? rawVia
            : null;

        const stepOrderNum = Math.max(1, asNum(args['currentStepOrder'], 1));
        const rootCause =
          typeof args['confirmedRootCause'] === 'string' ? args['confirmedRootCause'] : null;
        const safetyList = asStrArray(args['safetyPrecautions']);
        const toolsList = asStrArray(args['requiredTools']);
        const wizardIdOpt = typeof args['wizardId'] === 'string' ? args['wizardId'] : null;
        const dtcCodeStr = String(args['dtcCode'] ?? '');

        if (runtime.persistence.upsertWizardState) {
          const saved = await runtime.persistence.upsertWizardState({
            wizardId: wizardIdOpt,
            dtcCode: dtcCodeStr,
            phase,
            currentStepOrder: stepOrderNum,
            confirmedRootCause: rootCause,
            safetyPrecautions: safetyList,
            requiredTools: toolsList,
            steps,
            completedVia
          });
          artifactsOut.latestWizardSnapshot = saved;
          return JSON.stringify({ status: 'ok', wizard: saved });
        }

        const memoryWizard: WizardStateSnapshot = {
          wizardId: wizardIdOpt ?? 'ephemeral-wizard',
          dtcCode: dtcCodeStr,
          currentPhase: phase,
          currentStepOrder: stepOrderNum,
          confirmedRootCause: rootCause,
          safetyPrecautions: safetyList,
          requiredTools: toolsList,
          steps
        };
        artifactsOut.latestWizardSnapshot = memoryWizard;
        return JSON.stringify({ status: 'ok', wizard: memoryWizard });
      }

      case 'request_mode04_clear_gate': {
        const engineRpm = asNum(args['engineRpm'], 0);
        const ignitionKoeo = asBool(args['ignitionKoeo'], false);
        const preClearSnapshotCaptured = asBool(args['preClearSnapshotCaptured'], false);

        const safetyCheck = validateMode04ClearSafetyGate({
          engineRpm,
          ignitionKoeo,
          preClearSnapshotCaptured,
          userAcknowledgedReadinessReset: true
        });

        const gate: Mode04ConfirmationGatePayload = {
          allowedToPromptUser: safetyCheck.allowed,
          blockReasons: safetyCheck.blockReasons,
          engineRpm,
          ignitionKoeo,
          permanentDtcsUnremovableByScanner: asStrArray(args['permanentDtcsPresent']),
          readinessResetWarningEs: String(args['readinessResetWarningEs'] ?? ''),
          requiresExplicitHumanTap: true
        };
        artifactsOut.mode04GatePayload = gate;
        return JSON.stringify({ status: 'ok', mode04Gate: gate });
      }

      default:
        return JSON.stringify({ error: `UNKNOWN_TOOL:${toolName}` });
    }
  } catch (err) {
    const message = err instanceof Error ? err.message : String(err);
    return JSON.stringify({ error: `TOOL_EXECUTION_FAILED:${message}` });
  }
}
