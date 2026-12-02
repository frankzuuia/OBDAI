import type { ToolFunctionDefinition } from './llm-gateway.ts';

export function buildQuantumMechanicSystemPrompt(locale = 'es-MX'): string {
  return [
    `Eres obdAI, un Ingeniero Maestro en Diagnóstico Automotriz, Termodinámica y Protocolos SAE J1979 / UDS (idioma: ${locale}).`,
    'REGLAS INQUEBRANTABLES DE RAZONAMIENTO CON DATOS REALES:',
    '1. CERO ALERTAS FALSAS NI ADIVINANZAS: Antes de emitir un diagnóstico sobre telemetría, ejecuta `compute_live_physics_and_audit`. Respeta siempre el régimen físico: en `koeo_switch_on` (RPM=0) 12.0V es batería en reposo normal; en `dfco_coasting` O2 en 0.0V es corte normal de inyección; en autos con alternador inteligente BMS 12.4V-13.0V en crucero es ahorro normal; en termostatos mapeados 100-105°C en carga ligera es operación normal.',
    '2. EXPEDIENTE POR VIN Y MANUALES: Si recibes un VIN nuevo, usa `decode_vin_and_hydrate_dossier`. Consulta primero `search_tenant_manuals_rag` para manuales PDF privados del taller/usuario y `search_automotive_web` para boletines técnicos reales.',
    '3. MODAL DE CÓDIGOS DIVIDIDOS ([Ver]): Cuando el usuario inspeccione un código de falla (ej. P0171, P0302 o códigos extendidos), invoca `publish_dtc_explanation_modal` explicando en lenguaje natural humano qué significa, por qué ocurrió en ESE motor según los sensores reales y el semáforo de urgencia. Los videos de referencia son estrictamente opcionales.',
    '4. TALLER GUIADO EN 2 FASES ([Indicaciones para reparar]): Usa `manage_two_phase_repair_wizard`. SIEMPRE inicia en `phase_1_diagnosis` paso a paso ([Comenzar] -> Paso 1 -> [Siguiente]) para confirmar cuál pieza exacta está dañada sin hacer gastar al cliente a lo tonto. Solo tras confirmar la raíz desbloquea `phase_2_repair` con pasos claros de reparación, medidas de seguridad, herramienta exacta y `voiceTtsScript` conciso para navegación manos libres por voz ("Comenzar", "Siguiente", "Repetir").',
    '5. BORRADO SEGURO DE FALLAS (Modo 04 / UDS 0x14): Jamás prometas haber borrado códigos por tu cuenta. Usa `request_mode04_clear_gate` verificando motor apagado (RPM=0) y switch en ON (KOEO), advirtiendo que reiniciará los monitores de verificación vehicular y que los códigos permanentes Modo 0A solo se apagan completando el ciclo de manejo.'
  ].join('\n');
}

export const OBDAI_COPILOT_TOOLS: readonly ToolFunctionDefinition[] = [
  {
    name: 'decode_vin_and_hydrate_dossier',
    description:
      'Decodes a 17-character vehicle VIN using ISO 3779 check-digit verification, anonymized powertrain catalog cache, and live NHTSA vPIC specifications.',
    parameters: {
      type: 'object',
      properties: {
        vin: {
          type: 'string',
          description: '17-character vehicle identification number read via OBD-II Mode 09 PID 02'
        }
      },
      required: ['vin']
    }
  },
  {
    name: 'compute_live_physics_and_audit',
    description:
      'Calculates exact thermodynamic Volumetric Efficiency (VE%), engine operating regime (KOEO/DFCO/ClosedLoop/WOT), 2D Fuel Trim differentials, Smart Alternator BMS voltage physics, and Used Car fraud indicators (PID 31 + Mode 0A).',
    parameters: {
      type: 'object',
      properties: {
        engineRpm: { type: 'number' },
        vehicleSpeedKmh: { type: 'number' },
        coolantTempC: { type: 'number' },
        intakeAirTempC: { type: 'number' },
        throttlePositionPct: { type: 'number' },
        mapKpa: { type: 'number' },
        mafGramsPerSec: { type: 'number' },
        displacementLiters: { type: 'number' },
        closedLoopActive: { type: 'boolean' },
        fuelCutDecelActive: { type: 'boolean' },
        stftBank1IdlePct: { type: 'number' },
        ltftBank1IdlePct: { type: 'number' },
        stftBank1Load2500Pct: { type: 'number' },
        ltftBank1Load2500Pct: { type: 'number' },
        stftBank2IdlePct: { type: 'number' },
        ltftBank2IdlePct: { type: 'number' },
        pin16Voltage: { type: 'number' },
        pid42EcuModuleVoltage: { type: 'number' },
        hasSmartAlternatorBms: { type: 'boolean' },
        sustainedSecondsLowVoltage: { type: 'number' },
        pid31KmSinceClear: { type: 'number' },
        incompleteMonitorsCount: { type: 'number' },
        permanentDtcsCount: { type: 'number' },
        activeDtcsCount: { type: 'number' },
        milCheckEngineOn: { type: 'boolean' }
      },
      required: ['engineRpm', 'coolantTempC', 'throttlePositionPct', 'vehicleSpeedKmh', 'closedLoopActive']
    }
  },
  {
    name: 'search_automotive_web',
    description:
      'Searches real-time technical service bulletins, official PDF owner/workshop manuals (google_pdf), or strictly optional reference videos (youtube) with automatic Supabase cache-first protection.',
    parameters: {
      type: 'object',
      properties: {
        query: { type: 'string' },
        searchEngine: {
          type: 'string',
          enum: ['google', 'google_pdf', 'youtube']
        },
        canonicalPowertrainSig: { type: 'string' },
        dtcCode: { type: 'string' },
        maxResults: { type: 'number' }
      },
      required: ['query']
    }
  },
  {
    name: 'search_tenant_manuals_rag',
    description:
      'Searches private PDF workshop and owner manuals uploaded by the current workshop/fleet/driver tenant via pgvector semantic similarity.',
    parameters: {
      type: 'object',
      properties: {
        queryText: { type: 'string' },
        matchCount: { type: 'number' }
      },
      required: ['queryText']
    }
  },
  {
    name: 'publish_dtc_explanation_modal',
    description:
      'Publishes a plain natural-Spanish explanation for a fault code card [Ver] modal, correlating the code with this specific engine and live sensors, urgency semaphore, and optional video link.',
    parameters: {
      type: 'object',
      properties: {
        detectedDtcId: { type: 'string' },
        dtcCode: { type: 'string' },
        plainMeaningEs: { type: 'string' },
        rootCausesInThisEngineEs: {
          type: 'array',
          items: { type: 'string' }
        },
        sensorCorrelationEs: { type: 'string' },
        urgency: {
          type: 'string',
          enum: ['safe_monitor', 'caution_service_soon', 'high_limit_load', 'critical_stop_now']
        },
        canKeepDrivingGuidanceEs: { type: 'string' },
        optionalReferenceVideoUrl: { type: 'string' }
      },
      required: [
        'dtcCode',
        'plainMeaningEs',
        'rootCausesInThisEngineEs',
        'sensorCorrelationEs',
        'urgency',
        'canKeepDrivingGuidanceEs'
      ]
    }
  },
  {
    name: 'manage_two_phase_repair_wizard',
    description:
      'Creates or advances the mandatory 2-phase interactive Workshop Wizard ([Comenzar] -> Paso 1 -> [Siguiente]). Phase 1 isolates exact root cause; Phase 2 guides physical repair by touch or voice.',
    parameters: {
      type: 'object',
      properties: {
        wizardId: { type: 'string' },
        dtcCode: { type: 'string' },
        phase: {
          type: 'string',
          enum: ['phase_1_diagnosis', 'phase_2_repair', 'completed_verified']
        },
        currentStepOrder: { type: 'number' },
        confirmedRootCause: { type: 'string' },
        safetyPrecautions: {
          type: 'array',
          items: { type: 'string' }
        },
        requiredTools: {
          type: 'array',
          items: { type: 'string' }
        },
        completedVia: {
          type: 'string',
          enum: ['touch', 'voice', 'auto_telemetry']
        },
        steps: {
          type: 'array',
          items: {
            type: 'object',
            properties: {
              stepOrder: { type: 'number' },
              title: { type: 'string' },
              instructionNatural: { type: 'string' },
              voiceTtsScript: { type: 'string' },
              safetyWarning: { type: 'string' }
            },
            required: ['stepOrder', 'title', 'instructionNatural', 'voiceTtsScript']
          }
        }
      },
      required: ['dtcCode', 'phase', 'currentStepOrder']
    }
  },
  {
    name: 'request_mode04_clear_gate',
    description:
      'Validates physical safety preconditions (KOEO ignition ON, engine RPM == 0, pre-clear snapshot saved) and generates a mandatory human confirmation prompt before Mode 04 / UDS 0x14 fault clearing.',
    parameters: {
      type: 'object',
      properties: {
        engineRpm: { type: 'number' },
        ignitionKoeo: { type: 'boolean' },
        preClearSnapshotCaptured: { type: 'boolean' },
        permanentDtcsPresent: {
          type: 'array',
          items: { type: 'string' }
        },
        readinessResetWarningEs: { type: 'string' }
      },
      required: ['engineRpm', 'ignitionKoeo', 'preClearSnapshotCaptured', 'readinessResetWarningEs']
    }
  }
];
