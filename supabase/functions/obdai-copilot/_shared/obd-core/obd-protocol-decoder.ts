import type { Enums } from './database.types.ts';

type IgnitionType = Enums<'ignition_type'>;

const SYSTEM_LETTERS: readonly ['P', 'C', 'B', 'U'] = ['P', 'C', 'B', 'U'];

export interface DecodedSaeJ2012Dtc {
  readonly code: string;
  readonly systemDomain: 'powertrain' | 'chassis' | 'body' | 'network';
  readonly isManufacturerSpecific: boolean;
  readonly rawHex: string;
}

export interface DecodedUdsDtc {
  readonly code: string;
  readonly failureTypeByteHex: string;
  readonly statusMask: number;
  readonly testFailed: boolean;
  readonly pendingDtc: boolean;
  readonly confirmedDtc: boolean;
  readonly warningIndicatorRequested: boolean;
}

export interface ReadinessSummary {
  readonly milCheckEngineOn: boolean;
  readonly ecuReportedDtcCount: number;
  readonly ignitionType: IgnitionType;
  readonly supportedMonitorsCount: number;
  readonly incompleteMonitors: readonly string[];
}

export interface UsedCarAuditVector {
  readonly pid31KmSinceClear: number | null;
  readonly incompleteMonitorsCount: number;
  readonly permanentDtcsCount: number;
  readonly activeDtcsCount: number;
  readonly milCheckEngineOn: boolean;
  readonly recentClearSuspected: boolean;
  readonly hiddenPermanentFaultDetected: boolean;
}

export interface Mode04ClearSafetyRequest {
  readonly engineRpm: number;
  readonly ignitionKoeo: boolean;
  readonly userAcknowledgedReadinessReset: boolean;
  readonly preClearSnapshotCaptured: boolean;
}

export interface Mode04ClearGateResult {
  readonly allowed: boolean;
  readonly blockReasons: readonly string[];
}

function toHexByte(value: number): string {
  return (value & 0xff).toString(16).toUpperCase().padStart(2, '0');
}

export function decodeSaeJ2012TwoByteDtc(highByte: number, lowByte: number): DecodedSaeJ2012Dtc | null {
  const hi = highByte & 0xff;
  const lo = lowByte & 0xff;
  if (hi === 0 && lo === 0) {
    return null;
  }

  const sysIndex = (hi >> 6) & 0x03;
  const secondDigit = (hi >> 4) & 0x03;
  const thirdNibble = (hi & 0x0f).toString(16).toUpperCase();
  const lowHex = toHexByte(lo);
  const letter = SYSTEM_LETTERS[sysIndex] ?? 'P';

  const systemDomainMap = {
    P: 'powertrain',
    C: 'chassis',
    B: 'body',
    U: 'network'
  } as const;

  return {
    code: `${letter}${secondDigit}${thirdNibble}${lowHex}`,
    systemDomain: systemDomainMap[letter],
    isManufacturerSpecific: secondDigit === 1 || secondDigit === 3,
    rawHex: `${toHexByte(hi)}${lowHex}`
  };
}

export function decodeUdsService19Dtc(
  dtcHigh: number,
  dtcMiddle: number,
  dtcLowFtb: number,
  statusByte: number
): DecodedUdsDtc | null {
  const base = decodeSaeJ2012TwoByteDtc(dtcHigh, dtcMiddle);
  if (!base) return null;

  const ftbHex = toHexByte(dtcLowFtb);
  const status = statusByte & 0xff;

  return {
    code: `${base.code}-${ftbHex}`,
    failureTypeByteHex: ftbHex,
    statusMask: status,
    testFailed: (status & 0x01) !== 0,
    pendingDtc: (status & 0x04) !== 0,
    confirmedDtc: (status & 0x08) !== 0,
    warningIndicatorRequested: (status & 0x80) !== 0
  };
}

function parseHexTokenBytes(hexPayload: string): number[] {
  let compact = '';
  for (let i = 0; i < hexPayload.length; i += 1) {
    const ch = hexPayload.charAt(i).toUpperCase();
    const code = ch.charCodeAt(0);
    const isHex = (code >= 48 && code <= 57) || (code >= 65 && code <= 70);
    if (isHex) compact += ch;
  }
  const bytes: number[] = [];
  for (let i = 0; i + 1 < compact.length; i += 2) {
    bytes.push(Number.parseInt(compact.slice(i, i + 2), 16));
  }
  return bytes;
}

export interface ReassembledEcuMessage {
  readonly ecuHeader: string;
  readonly ecuModuleName: string;
  readonly payloadBytes: readonly number[];
}

export function resolveStandardCanEcuName(ecuHeader: string): string {
  const upper = ecuHeader.toUpperCase();
  if (upper === '7E8' || upper === '18DAF110') return 'ECM Motor';
  if (upper === '7E9' || upper === '18DAF118') return 'TCM Transmisión';
  if (upper === '7EA' || upper === '18DAF128') return 'Módulo Híbrido / Chasis';
  return `ECU ${upper}`;
}

/**
 * Reassembles ISO 15765-2 (ISO-TP) Single Frame and Multi-Frame CAN responses
 * strictly isolated per source ECU arbitration header (ATH1 enabled) so simultaneous
 * Engine (7E8) and Transmission (7E9) frames never corrupt each other.
 */
export function demultiplexIsoTpCanLines(rawLines: readonly string[]): ReassembledEcuMessage[] {
  interface EcuAssemblyState {
    expectedLength: number;
    buffer: number[];
    completedPayloads: number[][];
  }

  const states = new Map<string, EcuAssemblyState>();

  for (const rawLine of rawLines) {
    const trimmed = rawLine.trim().toUpperCase();
    if (trimmed.length < 5) continue;

    // Standard 11-bit CAN header (3 hex chars) or 29-bit CAN header (8 hex chars)
    const firstSpace = trimmed.indexOf(' ');
    let header: string;
    let rest: string;
    if (firstSpace === 3 || firstSpace === 8) {
      header = trimmed.slice(0, firstSpace);
      rest = trimmed.slice(firstSpace + 1);
    } else if (trimmed.startsWith('18DA') && trimmed.length >= 10) {
      header = trimmed.slice(0, 8);
      rest = trimmed.slice(8);
    } else {
      header = trimmed.slice(0, 3);
      rest = trimmed.slice(3);
    }

    const frameBytes = parseHexTokenBytes(rest);
    if (frameBytes.length === 0) continue;

    let state = states.get(header);
    if (!state) {
      state = { expectedLength: 0, buffer: [], completedPayloads: [] };
      states.set(header, state);
    }

    const pciByte = frameBytes[0] ?? 0;
    const frameType = (pciByte >> 4) & 0x0f;

    if (frameType === 0) {
      // Single Frame: low nibble = payload byte count (1..7)
      const sfLen = pciByte & 0x0f;
      if (sfLen > 0 && frameBytes.length >= 1 + sfLen) {
        state.completedPayloads.push(frameBytes.slice(1, 1 + sfLen));
      }
    } else if (frameType === 1 && frameBytes.length >= 2) {
      // First Frame: 12-bit total length across pci low nibble + byte 1
      const totalLen = ((pciByte & 0x0f) << 8) | (frameBytes[1] ?? 0);
      state.expectedLength = totalLen;
      state.buffer = frameBytes.slice(2);
    } else if (frameType === 2 && state.expectedLength > 0) {
      // Consecutive Frame: append up to 7 data bytes until expectedLength reached
      const remaining = state.expectedLength - state.buffer.length;
      const chunk = frameBytes.slice(1, 1 + remaining);
      state.buffer.push(...chunk);
      if (state.buffer.length >= state.expectedLength) {
        state.completedPayloads.push(state.buffer.slice(0, state.expectedLength));
        state.expectedLength = 0;
        state.buffer = [];
      }
    }
  }

  const results: ReassembledEcuMessage[] = [];
  for (const [ecuHeader, state] of states.entries()) {
    for (const payload of state.completedPayloads) {
      results.push({
        ecuHeader,
        ecuModuleName: resolveStandardCanEcuName(ecuHeader),
        payloadBytes: payload
      });
    }
  }
  return results;
}

export function decodePid0101Readiness(
  byteA: number,
  byteB: number,
  byteC: number,
  byteD: number
): ReadinessSummary {
  const milCheckEngineOn = (byteA & 0x80) !== 0;
  const ecuReportedDtcCount = byteA & 0x7f;
  const isCompressionDiesel = (byteB & 0x08) !== 0;
  const ignitionType: IgnitionType = isCompressionDiesel ? 'compression_diesel' : 'spark_gasoline';

  const incomplete: string[] = [];
  let supportedCount = 0;

  // Common continuous monitors in Byte B (bits 0..2 availability, bits 4..6 incompleteness)
  const continuousDefs: readonly [number, number, string][] = [
    [0x01, 0x10, 'misfire'],
    [0x02, 0x20, 'fuel_system'],
    [0x04, 0x40, 'comprehensive_components']
  ];

  for (const [availBit, incBit, name] of continuousDefs) {
    if ((byteB & availBit) !== 0) {
      supportedCount += 1;
      if ((byteB & incBit) !== 0) incomplete.push(name);
    }
  }

  const nonContinuousDefs: readonly [number, number, string][] = isCompressionDiesel
    ? [
        [0x01, 0x01, 'nmhc_catalyst'],
        [0x02, 0x02, 'nox_scr_aftertreatment'],
        [0x08, 0x08, 'boost_pressure'],
        [0x20, 0x20, 'exhaust_gas_sensor'],
        [0x40, 0x40, 'pm_filter_dpf'],
        [0x80, 0x80, 'egr_vvt_system']
      ]
    : [
        [0x01, 0x01, 'catalyst'],
        [0x02, 0x02, 'heated_catalyst'],
        [0x04, 0x04, 'evaporative_system'],
        [0x08, 0x08, 'secondary_air_system'],
        [0x20, 0x20, 'oxygen_sensor'],
        [0x40, 0x40, 'oxygen_sensor_heater'],
        [0x80, 0x80, 'egr_vvt_system']
      ];

  for (const [availMask, incMask, name] of nonContinuousDefs) {
    if ((byteC & availMask) !== 0) {
      supportedCount += 1;
      if ((byteD & incMask) !== 0) incomplete.push(name);
    }
  }

  return {
    milCheckEngineOn,
    ecuReportedDtcCount,
    ignitionType,
    supportedMonitorsCount: supportedCount,
    incompleteMonitors: incomplete
  };
}

export function evaluateUsedCarAuditVector(params: {
  readonly pid31KmSinceClear: number | null;
  readonly incompleteMonitorsCount: number;
  readonly permanentDtcsCount: number;
  readonly activeDtcsCount: number;
  readonly milCheckEngineOn: boolean;
}): UsedCarAuditVector {
  const recentClearSuspected =
    !params.milCheckEngineOn &&
    ((params.pid31KmSinceClear !== null && params.pid31KmSinceClear < 80 && params.incompleteMonitorsCount >= 2) ||
      params.incompleteMonitorsCount >= 3);

  const hiddenPermanentFaultDetected = !params.milCheckEngineOn && params.permanentDtcsCount > 0;

  return {
    ...params,
    recentClearSuspected,
    hiddenPermanentFaultDetected
  };
}

export function validateMode04ClearSafetyGate(
  req: Mode04ClearSafetyRequest
): Mode04ClearGateResult {
  const blockReasons: string[] = [];

  if (!req.ignitionKoeo) {
    blockReasons.push('IGNITION_KOEO_REQUIRED');
  }
  if (req.engineRpm > 0) {
    blockReasons.push('ENGINE_MUST_BE_OFF_RPM_ZERO');
  }
  if (!req.userAcknowledgedReadinessReset) {
    blockReasons.push('EXPLICIT_USER_READINESS_CONFIRMATION_REQUIRED');
  }
  if (!req.preClearSnapshotCaptured) {
    blockReasons.push('PRE_CLEAR_FORENSIC_SNAPSHOT_REQUIRED');
  }

  return {
    allowed: blockReasons.length === 0,
    blockReasons
  };
}
