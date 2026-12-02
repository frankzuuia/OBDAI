import type { Enums } from './database.types.js';

export type ScannerChipsetFamily = Enums<'scanner_chipset_family'>;

export interface GattCharacteristicDescriptor {
  readonly uuid: string;
  readonly canWrite: boolean;
  readonly canWriteWithoutResponse: boolean;
  readonly canNotify: boolean;
  readonly canIndicate: boolean;
}

export interface GattServiceDescriptor {
  readonly serviceUuid: string;
  readonly characteristics: readonly GattCharacteristicDescriptor[];
}

export interface ResolvedBleUartPipe {
  readonly profileName: string;
  readonly serviceUuid: string;
  readonly rxNotifyUuid: string;
  readonly txWriteUuid: string;
  readonly preferWriteWithoutResponse: boolean;
  readonly discoveryMethod: 'known_vendor_profile' | 'heuristic_gatt_probe';
}

export interface KnownBleObdProfile {
  readonly profileName: string;
  readonly serviceUuid: string;
  readonly rxNotifyUuid: string;
  readonly txWriteUuid: string;
}

export const KNOWN_BLE_OBD_PROFILES: readonly KnownBleObdProfile[] = [
  {
    profileName: 'OBD_FFF0_VEEPEAK_OBDLINK_CX_CARISTA',
    serviceUuid: '0000fff0-0000-1000-8000-00805f9b34fb',
    rxNotifyUuid: '0000fff1-0000-1000-8000-00805f9b34fb',
    txWriteUuid: '0000fff2-0000-1000-8000-00805f9b34fb'
  },
  {
    profileName: 'OBD_FFF0_REVERSED_TX_FFF1_RX_FFF2',
    serviceUuid: '0000fff0-0000-1000-8000-00805f9b34fb',
    rxNotifyUuid: '0000fff2-0000-1000-8000-00805f9b34fb',
    txWriteUuid: '0000fff1-0000-1000-8000-00805f9b34fb'
  },
  {
    profileName: 'OBD_FFE0_HM10_VIECAR_KONNWEI',
    serviceUuid: '0000ffe0-0000-1000-8000-00805f9b34fb',
    rxNotifyUuid: '0000ffe1-0000-1000-8000-00805f9b34fb',
    txWriteUuid: '0000ffe1-0000-1000-8000-00805f9b34fb'
  },
  {
    profileName: 'VLINKER_IOS_VLINK_UNIFIED',
    serviceUuid: 'e7810a71-73ae-499d-8c15-faa9aef0c3f2',
    rxNotifyUuid: 'bef8d6c9-9c21-4c9e-b632-bd58c1009f9f',
    txWriteUuid: 'bef8d6c9-9c21-4c9e-b632-bd58c1009f9f'
  },
  {
    profileName: 'MICROCHIP_ISSC_TRANSPARENT_UART',
    serviceUuid: '49535343-fe7d-4ae5-8fa9-9fafd205e455',
    rxNotifyUuid: '49535343-1e4d-4bd9-ba61-23c647249616',
    txWriteUuid: '49535343-8841-43f4-a8d4-ecbe34729bb3'
  },
  {
    profileName: 'NORDIC_UART_SERVICE_NUS',
    serviceUuid: '6e400001-b5a3-f393-e0a9-e50e24dcca9e',
    rxNotifyUuid: '6e400003-b5a3-f393-e0a9-e50e24dcca9e',
    txWriteUuid: '6e400002-b5a3-f393-e0a9-e50e24dcca9e'
  },
  {
    profileName: 'VENDOR_18F0_SERIAL_BRIDGE',
    serviceUuid: '000018f0-0000-1000-8000-00805f9b34fb',
    rxNotifyUuid: '00002af0-0000-1000-8000-00805f9b34fb',
    txWriteUuid: '00002af1-0000-1000-8000-00805f9b34fb'
  }
];

const STANDARD_BLUETOOTH_SIG_SERVICES = new Set<string>([
  '00001800-0000-1000-8000-00805f9b34fb', // Generic Access
  '00001801-0000-1000-8000-00805f9b34fb', // Generic Attribute
  '0000180a-0000-1000-8000-00805f9b34fb', // Device Information
  '0000180f-0000-1000-8000-00805f9b34fb'  // Battery Service
]);

export function normalizeBleUuid(uuid: string): string {
  const lower = uuid.trim().toLowerCase();
  if (lower.length === 4) {
    return `0000${lower}-0000-1000-8000-00805f9b34fb`;
  }
  return lower;
}

export function resolveUniversalBleObdPipe(
  discoveredServices: readonly GattServiceDescriptor[]
): ResolvedBleUartPipe | null {
  // Pass 1: Match against verified commercial profiles while honoring actual R/W/Notify flags
  for (const known of KNOWN_BLE_OBD_PROFILES) {
    const svc = discoveredServices.find(
      (s) => normalizeBleUuid(s.serviceUuid) === known.serviceUuid
    );
    if (!svc) continue;

    const rx = svc.characteristics.find(
      (c) => normalizeBleUuid(c.uuid) === known.rxNotifyUuid && (c.canNotify || c.canIndicate)
    );
    const tx = svc.characteristics.find(
      (c) =>
        normalizeBleUuid(c.uuid) === known.txWriteUuid &&
        (c.canWrite || c.canWriteWithoutResponse)
    );
    if (rx && tx) {
      return {
        profileName: known.profileName,
        serviceUuid: known.serviceUuid,
        rxNotifyUuid: normalizeBleUuid(rx.uuid),
        txWriteUuid: normalizeBleUuid(tx.uuid),
        preferWriteWithoutResponse: tx.canWriteWithoutResponse && !tx.canWrite,
        discoveryMethod: 'known_vendor_profile'
      };
    }
  }

  // Pass 2: Universal GATT UART Heuristic for unknown/white-label BLE scanners
  for (const svc of discoveredServices) {
    const normSvc = normalizeBleUuid(svc.serviceUuid);
    if (STANDARD_BLUETOOTH_SIG_SERVICES.has(normSvc)) continue;

    const notifyChar = svc.characteristics.find((c) => c.canNotify || c.canIndicate);
    const writeChar = svc.characteristics.find(
      (c) => c.canWrite || c.canWriteWithoutResponse
    );
    if (notifyChar && writeChar) {
      return {
        profileName: 'UNIVERSAL_HEURISTIC_GATT_UART',
        serviceUuid: normSvc,
        rxNotifyUuid: normalizeBleUuid(notifyChar.uuid),
        txWriteUuid: normalizeBleUuid(writeChar.uuid),
        preferWriteWithoutResponse: writeChar.canWriteWithoutResponse && !writeChar.canWrite,
        discoveryMethod: 'heuristic_gatt_probe'
      };
    }
  }

  return null;
}

export interface HandshakeProbeEvidence {
  readonly atiResponse: string;
  readonly stiResponse?: string | null;
  readonly vtiResponse?: string | null;
  readonly ats0Accepted: boolean;
  readonly ath1Accepted: boolean;
  readonly atalAccepted: boolean;
}

export interface ScannerExecutionProfile {
  readonly chipsetFamily: ScannerChipsetFamily;
  readonly isSuspectV21Clone: boolean;
  readonly useSpacesOff: boolean;
  readonly useHeadersOn: boolean;
  readonly useLongFrames: boolean;
  readonly adaptiveTimingMode: 0 | 1 | 2;
  readonly optimalTimeoutHex: string;
}

export function buildScannerExecutionProfile(
  probe: HandshakeProbeEvidence
): ScannerExecutionProfile {
  const ati = probe.atiResponse.trim().toUpperCase();
  const sti = (probe.stiResponse ?? '').trim().toUpperCase();
  const vti = (probe.vtiResponse ?? '').trim().toUpperCase();

  if (sti.startsWith('STN')) {
    return {
      chipsetFamily: 'stn1110_stn2120',
      isSuspectV21Clone: false,
      useSpacesOff: probe.ats0Accepted,
      useHeadersOn: true,
      useLongFrames: true,
      adaptiveTimingMode: 2,
      optimalTimeoutHex: '19'
    };
  }

  if (vti.includes('VLINKER') || vti.includes('MIC33')) {
    return {
      chipsetFamily: 'mic3322_vlinker',
      isSuspectV21Clone: false,
      useSpacesOff: probe.ats0Accepted,
      useHeadersOn: true,
      useLongFrames: true,
      adaptiveTimingMode: 2,
      optimalTimeoutHex: '19'
    };
  }

  // Elm Electronics never released a v2.1 chip; "ELM327 v2.1" or failing ATS0/ATAL marks a clone
  const reportsV21 = ati.includes('ELM327 V2.1');
  if (reportsV21 || !probe.ats0Accepted || !probe.atalAccepted) {
    return {
      chipsetFamily: 'elm327_v21_clone',
      isSuspectV21Clone: true,
      useSpacesOff: false,
      useHeadersOn: probe.ath1Accepted,
      useLongFrames: probe.atalAccepted,
      adaptiveTimingMode: 0,
      optimalTimeoutHex: '64'
    };
  }

  if (ati.includes('ELM327 V1.5')) {
    return {
      chipsetFamily: 'elm327_v15_compat',
      isSuspectV21Clone: false,
      useSpacesOff: true,
      useHeadersOn: probe.ath1Accepted,
      useLongFrames: true,
      adaptiveTimingMode: 1,
      optimalTimeoutHex: '32'
    };
  }

  if (ati.includes('ELM327')) {
    return {
      chipsetFamily: 'elm327_genuine',
      isSuspectV21Clone: false,
      useSpacesOff: true,
      useHeadersOn: true,
      useLongFrames: true,
      adaptiveTimingMode: 1,
      optimalTimeoutHex: '32'
    };
  }

  return {
    chipsetFamily: 'unknown',
    isSuspectV21Clone: false,
    useSpacesOff: probe.ats0Accepted,
    useHeadersOn: probe.ath1Accepted,
    useLongFrames: probe.atalAccepted,
    adaptiveTimingMode: 1,
    optimalTimeoutHex: '4B'
  };
}
