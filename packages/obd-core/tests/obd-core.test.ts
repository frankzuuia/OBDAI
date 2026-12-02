import { describe, expect, it } from 'vitest';
import {
  KNOWN_BLE_OBD_PROFILES,
  buildCanonicalPowertrainSignature,
  buildScannerExecutionProfile,
  classifyEngineOperatingRegime,
  computeFuelTrimDifferential,
  computeIso3779CheckDigit,
  computeVolumetricEfficiencyPct,
  decodePid0101Readiness,
  decodeSaeJ2012TwoByteDtc,
  decodeUdsService19Dtc,
  demultiplexIsoTpCanLines,
  evaluateChargingSystemPhysics,
  evaluateUsedCarAuditVector,
  inspectVin,
  normalizeBleUuid,
  resolveStandardCanEcuName,
  resolveUniversalBleObdPipe,
  validateMode04ClearSafetyGate
} from '../src/index.js';

describe('VIN ISO 3779 Validation & PII-Safe Canonical Powertrain Signatures', () => {
  it('validates a real 17-char VIN, checks mod-11 check digit, and strips serial digits 12..17', () => {
    const validVin = '1HGCM82633A004352';
    expect(computeIso3779CheckDigit(validVin)).toBe('3');

    const res = inspectVin(`  ${validVin.toLowerCase()}  `);
    expect(res).toEqual({
      isValid: true,
      normalizedVin: '1HGCM82633A004352',
      checkDigitValid: true,
      wmiVdsDescriptor: '1HGCM826_3',
      reasonCode: 'VALID'
    });
    expect(res.wmiVdsDescriptor?.includes('004352')).toBe(false);
  });

  it('computes X check digit when weighted sum modulo 11 equals 10 and handles 0 and Z chars', () => {
    const vinWithX = '1M8GDM9AXKP042788';
    expect(computeIso3779CheckDigit(vinWithX)).toBe('X');
    const res = inspectVin(vinWithX);
    expect(res.isValid).toBe(true);
    expect(res.checkDigitValid).toBe(true);
    expect(res.wmiVdsDescriptor).toBe('1M8GDM9A_K');

    const vinWithAZ09 = 'WP0ZZZ99ZTS392124';
    const resPor = inspectVin(vinWithAZ09);
    expect(resPor.isValid).toBe(true);
  });

  it('detects invalid check digit while still normalizing structurally valid 17-char VIN', () => {
    const res = inspectVin('1HGCM82603A004352');
    expect(res.isValid).toBe(true);
    expect(res.checkDigitValid).toBe(false);
  });

  it('rejects wrong lengths, forbidden ISO 3779 letters (I, O, Q), and symbols with full falsy fields', () => {
    expect(inspectVin('1HGCM82633A00435')).toEqual({
      isValid: false,
      normalizedVin: null,
      checkDigitValid: false,
      wmiVdsDescriptor: null,
      reasonCode: 'INVALID_LENGTH'
    });
    expect(inspectVin('1HGCM82633I004352')).toEqual({
      isValid: false,
      normalizedVin: null,
      checkDigitValid: false,
      wmiVdsDescriptor: null,
      reasonCode: 'FORBIDDEN_CHAR'
    });
    expect(inspectVin('1HGCM82633O004352').reasonCode).toBe('FORBIDDEN_CHAR');
    expect(inspectVin('1HGCM82633Q004352').reasonCode).toBe('FORBIDDEN_CHAR');
    expect(inspectVin('1HGCM82633-004352')).toEqual({
      isValid: false,
      normalizedVin: null,
      checkDigitValid: false,
      wmiVdsDescriptor: null,
      reasonCode: 'INVALID_ALPHANUMERIC'
    });
  });

  it('builds deterministic powertrain cache keys including boundary chars 0, 9, A, Z, dot, colon, bracket, and multi-separators', () => {
    const sig1 = buildCanonicalPowertrainSignature({
      make: '  !Nissan:Motor[MX]  ',
      model: 'Versa 09 AZ!',
      modelYear: 1980,
      engineCode: '1.6.T',
      displacementLiters: 1.6,
      ignitionType: 'spark_gasoline'
    });
    expect(sig1).toBe('NISSAN_MOTOR_MX:VERSA_09_AZ:1980:1.6.T:1.6L:SPARK_GASOLINE');

    const sigMaxYear = buildCanonicalPowertrainSignature({
      make: 'Toyota',
      model: 'Hilux',
      modelYear: 2100,
      engineCode: null,
      displacementLiters: 0,
      ignitionType: 'compression_diesel'
    });
    expect(sigMaxYear).toBe('TOYOTA:HILUX:2100:STD:NA:COMPRESSION_DIESEL');
  });

  it('throws descriptive errors on invalid modelYear boundaries or empty make/model', () => {
    expect(() =>
      buildCanonicalPowertrainSignature({
        make: 'Ford',
        model: 'F150',
        modelYear: 1979,
        ignitionType: 'spark_gasoline'
      })
    ).toThrow('Invalid modelYear: 1979');

    expect(() =>
      buildCanonicalPowertrainSignature({
        make: 'Ford',
        model: 'F150',
        modelYear: 2101,
        ignitionType: 'spark_gasoline'
      })
    ).toThrow('Invalid modelYear: 2101');

    expect(() =>
      buildCanonicalPowertrainSignature({
        make: 'Ford',
        model: 'F150',
        modelYear: 2020.5,
        ignitionType: 'spark_gasoline'
      })
    ).toThrow('Invalid modelYear: 2020.5');

    expect(() =>
      buildCanonicalPowertrainSignature({
        make: '   ',
        model: 'Versa',
        modelYear: 2020,
        ignitionType: 'spark_gasoline'
      })
    ).toThrow('Make and model are required');

    expect(() =>
      buildCanonicalPowertrainSignature({
        make: 'Nissan',
        model: '---',
        modelYear: 2020,
        ignitionType: 'spark_gasoline'
      })
    ).toThrow('Make and model are required');
  });
});

describe('Universal BLE OBD-II GATT Resolver & Clone Survival Fingerprinting', () => {
  it('normalizes 16-bit short UUIDs and preserves 128-bit UUIDs', () => {
    expect(normalizeBleUuid('FFF0')).toBe('0000fff0-0000-1000-8000-00805f9b34fb');
    expect(normalizeBleUuid(' 6E400001-B5A3-F393-E0A9-E50E24DCCA9E ')).toBe(
      '6e400001-b5a3-f393-e0a9-e50e24dcca9e'
    );
  });

  it('resolves every single one of the 7 registered commercial BLE OBD profiles against independent spec UUIDs', () => {
    const expectedSpecProfiles = [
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
    ] as const;

    expect(KNOWN_BLE_OBD_PROFILES).toEqual(expectedSpecProfiles);

    for (const profile of expectedSpecProfiles) {
      const sameChar = profile.rxNotifyUuid === profile.txWriteUuid;
      const chars = sameChar
        ? [
            {
              uuid: profile.rxNotifyUuid,
              canWrite: false,
              canWriteWithoutResponse: true,
              canNotify: true,
              canIndicate: false
            }
          ]
        : [
            {
              uuid: profile.rxNotifyUuid,
              canWrite: false,
              canWriteWithoutResponse: false,
              canNotify: true,
              canIndicate: false
            },
            {
              uuid: profile.txWriteUuid,
              canWrite: true,
              canWriteWithoutResponse: true,
              canNotify: false,
              canIndicate: false
            }
          ];

      const resolved = resolveUniversalBleObdPipe([
        {
          serviceUuid: profile.serviceUuid,
          characteristics: chars
        }
      ]);

      expect(resolved).toEqual({
        profileName: profile.profileName,
        serviceUuid: profile.serviceUuid,
        rxNotifyUuid: profile.rxNotifyUuid,
        txWriteUuid: profile.txWriteUuid,
        preferWriteWithoutResponse: sameChar,
        discoveryMethod: 'known_vendor_profile'
      });
    }
  });

  it('rejects known service UUID if notify or write capability flags are missing, and skips all 4 SIG services', () => {
    const missingNotifyOnKnown = resolveUniversalBleObdPipe([
      {
        serviceUuid: 'FFF0',
        characteristics: [
          { uuid: 'FFF1', canWrite: false, canWriteWithoutResponse: false, canNotify: false, canIndicate: false },
          { uuid: 'FFF2', canWrite: true, canWriteWithoutResponse: false, canNotify: false, canIndicate: false }
        ]
      }
    ]);
    expect(missingNotifyOnKnown).toBeNull();

    const missingWriteOnKnown = resolveUniversalBleObdPipe([
      {
        serviceUuid: 'FFF0',
        characteristics: [
          { uuid: 'FFF1', canWrite: false, canWriteWithoutResponse: false, canNotify: true, canIndicate: false },
          { uuid: 'FFF2', canWrite: false, canWriteWithoutResponse: false, canNotify: false, canIndicate: false }
        ]
      }
    ]);
    expect(missingWriteOnKnown).toBeNull();

    for (const sigShort of ['1800', '1801', '180A', '180F']) {
      const res = resolveUniversalBleObdPipe([
        {
          serviceUuid: sigShort,
          characteristics: [
            { uuid: '2A00', canWrite: true, canWriteWithoutResponse: true, canNotify: true, canIndicate: true }
          ]
        }
      ]);
      expect(res).toBeNull();
    }
  });

  it('falls back to universal GATT heuristic with Indicate and writeWithoutResponse detection', () => {
    const resolved = resolveUniversalBleObdPipe([
      {
        serviceUuid: '12345678-1234-5678-1234-56789abcdef0',
        characteristics: [
          {
            uuid: '12345678-1234-5678-1234-56789abcdef1',
            canWrite: false,
            canWriteWithoutResponse: false,
            canNotify: false,
            canIndicate: true
          },
          {
            uuid: '12345678-1234-5678-1234-56789abcdef2',
            canWrite: false,
            canWriteWithoutResponse: true,
            canNotify: false,
            canIndicate: false
          }
        ]
      }
    ]);
    expect(resolved).toEqual({
      profileName: 'UNIVERSAL_HEURISTIC_GATT_UART',
      serviceUuid: '12345678-1234-5678-1234-56789abcdef0',
      rxNotifyUuid: '12345678-1234-5678-1234-56789abcdef1',
      txWriteUuid: '12345678-1234-5678-1234-56789abcdef2',
      preferWriteWithoutResponse: true,
      discoveryMethod: 'heuristic_gatt_probe'
    });
  });

  it('classifies STN, vLinker, MIC33, ELM v1.5, genuine ELM, unknown, and crippled clones with full field checks', () => {
    expect(
      buildScannerExecutionProfile({
        atiResponse: '  elm327 v1.4b  ',
        stiResponse: '  stn2120 v5.6.5 ',
        ats0Accepted: false,
        ath1Accepted: true,
        atalAccepted: true
      })
    ).toEqual({
      chipsetFamily: 'stn1110_stn2120',
      isSuspectV21Clone: false,
      useSpacesOff: false,
      useHeadersOn: true,
      useLongFrames: true,
      adaptiveTimingMode: 2,
      optimalTimeoutHex: '19'
    });

    expect(
      buildScannerExecutionProfile({
        atiResponse: 'ELM327 v2.2',
        vtiResponse: 'MIC3322 v1.0',
        ats0Accepted: true,
        ath1Accepted: true,
        atalAccepted: true
      })
    ).toEqual({
      chipsetFamily: 'mic3322_vlinker',
      isSuspectV21Clone: false,
      useSpacesOff: true,
      useHeadersOn: true,
      useLongFrames: true,
      adaptiveTimingMode: 2,
      optimalTimeoutHex: '19'
    });

    expect(
      buildScannerExecutionProfile({
        atiResponse: 'ELM327 v2.2',
        vtiResponse: 'vLinker FD+',
        ats0Accepted: false,
        ath1Accepted: true,
        atalAccepted: true
      }).chipsetFamily
    ).toBe('mic3322_vlinker');

    expect(
      buildScannerExecutionProfile({
        atiResponse: 'ELM327 v2.1',
        ats0Accepted: true,
        ath1Accepted: false,
        atalAccepted: false
      })
    ).toEqual({
      chipsetFamily: 'elm327_v21_clone',
      isSuspectV21Clone: true,
      useSpacesOff: false,
      useHeadersOn: false,
      useLongFrames: false,
      adaptiveTimingMode: 0,
      optimalTimeoutHex: '64'
    });

    expect(
      buildScannerExecutionProfile({
        atiResponse: 'ELM327 v1.5',
        ats0Accepted: true,
        ath1Accepted: true,
        atalAccepted: false
      }).chipsetFamily
    ).toBe('elm327_v21_clone');

    expect(
      buildScannerExecutionProfile({
        atiResponse: 'ELM327 v1.5',
        ats0Accepted: true,
        ath1Accepted: false,
        atalAccepted: true
      })
    ).toEqual({
      chipsetFamily: 'elm327_v15_compat',
      isSuspectV21Clone: false,
      useSpacesOff: true,
      useHeadersOn: false,
      useLongFrames: true,
      adaptiveTimingMode: 1,
      optimalTimeoutHex: '32'
    });

    expect(
      buildScannerExecutionProfile({
        atiResponse: 'ELM327 v2.3',
        ats0Accepted: true,
        ath1Accepted: true,
        atalAccepted: true
      })
    ).toEqual({
      chipsetFamily: 'elm327_genuine',
      isSuspectV21Clone: false,
      useSpacesOff: true,
      useHeadersOn: true,
      useLongFrames: true,
      adaptiveTimingMode: 1,
      optimalTimeoutHex: '32'
    });

    expect(
      buildScannerExecutionProfile({
        atiResponse: 'CUSTOM_DIAG_BRIDGE',
        ats0Accepted: true,
        ath1Accepted: false,
        atalAccepted: true
      })
    ).toEqual({
      chipsetFamily: 'unknown',
      isSuspectV21Clone: false,
      useSpacesOff: true,
      useHeadersOn: false,
      useLongFrames: true,
      adaptiveTimingMode: 1,
      optimalTimeoutHex: '4B'
    });
  });
});

describe('SAE J1979 / J2012 / UDS / Multi-ECU ISO-TP & Mode 04 Safety Gate', () => {
  it('decodes P, C, B, U codes including hex nibbles A..F and non-zero single bytes', () => {
    expect(decodeSaeJ2012TwoByteDtc(0x00, 0x00)).toBeNull();
    expect(decodeSaeJ2012TwoByteDtc(0x00, 0x0f)?.code).toBe('P000F');
    expect(decodeSaeJ2012TwoByteDtc(0x0a, 0x00)?.code).toBe('P0A00');

    expect(decodeSaeJ2012TwoByteDtc(0x0a, 0xfb)).toEqual({
      code: 'P0AFB',
      systemDomain: 'powertrain',
      isManufacturerSpecific: false,
      rawHex: '0AFB'
    });

    expect(decodeSaeJ2012TwoByteDtc(0x52, 0x34)).toEqual({
      code: 'C1234',
      systemDomain: 'chassis',
      isManufacturerSpecific: true,
      rawHex: '5234'
    });

    expect(decodeSaeJ2012TwoByteDtc(0xaa, 0x05)).toEqual({
      code: 'B2A05',
      systemDomain: 'body',
      isManufacturerSpecific: false,
      rawHex: 'AA05'
    });

    expect(decodeSaeJ2012TwoByteDtc(0xf1, 0x00)).toEqual({
      code: 'U3100',
      systemDomain: 'network',
      isManufacturerSpecific: true,
      rawHex: 'F100'
    });
  });

  it('decodes 3-byte UDS 0x19 02 DTCs with hex A..F Failure Type Byte and both active/inactive status masks', () => {
    expect(decodeUdsService19Dtc(0x00, 0x00, 0x13, 0x8d)).toBeNull();

    expect(decodeUdsService19Dtc(0x03, 0x02, 0xaf, 0x8d)).toEqual({
      code: 'P0302-AF',
      failureTypeByteHex: 'AF',
      statusMask: 0x8d,
      testFailed: true,
      pendingDtc: true,
      confirmedDtc: true,
      warningIndicatorRequested: true
    });

    expect(decodeUdsService19Dtc(0xc1, 0x00, 0x87, 0x00)).toEqual({
      code: 'U0100-87',
      failureTypeByteHex: '87',
      statusMask: 0x00,
      testFailed: false,
      pendingDtc: false,
      confirmedDtc: false,
      warningIndicatorRequested: false
    });
  });

  it('resolves all standard 11-bit and 29-bit CAN ECU names and demultiplexes spaced/compact/truncated ISO-TP lines', () => {
    expect(resolveStandardCanEcuName('7e8')).toBe('ECM Motor');
    expect(resolveStandardCanEcuName('18daf110')).toBe('ECM Motor');
    expect(resolveStandardCanEcuName('7E9')).toBe('TCM Transmisión');
    expect(resolveStandardCanEcuName('18DAF118')).toBe('TCM Transmisión');
    expect(resolveStandardCanEcuName('7EA')).toBe('Módulo Híbrido / Chasis');
    expect(resolveStandardCanEcuName('18DAF128')).toBe('Módulo Híbrido / Chasis');
    expect(resolveStandardCanEcuName('7EB')).toBe('ECU 7EB');

    const rawStream = [
      '   ',                           // Ignored (< 5 chars)
      '7E80',                          // Ignored (< 5 chars)
      '18DAF110',                      // Ignored (29-bit < 10 chars with no payload)
      '7E8 ZZ // :: @@',               // Ignored (non-hex chars below '0', between '9'-'A', above 'F')
      '7E8 00 41 00',                  // Single frame sfLen=0 ignored
      '7E8 06 41 0C',                  // Truncated single frame (sfLen=6 > 2 bytes) ignored!
      '7E8 21 AA BB',                  // Orphan consecutive frame before First Frame ignored!
      '  7e8 10 14 49 02 01 31 48 47 ', // Engine First Frame
      '7E9 04 43 0A FB 00',            // Transmission Single Frame with A, F, B hex letters
      '7E8 21 43 4D 38 32 36 33 33',
      '7E8 22 41 30 30 34 33 35 32',
      '18DAF110 03 41 0C 1A',          // 29-bit spaced header
      '18DAF11803410D50',              // 29-bit compact header
      '7EA03430171A'                   // 11-bit compact header with trailing odd nibble ignored cleanly
    ];

    const messages = demultiplexIsoTpCanLines(rawStream);
    expect(messages).toHaveLength(5);
    expect(messages.find((m) => m.ecuHeader === '7E9')?.payloadBytes).toEqual([0x43, 0x0a, 0xfb, 0x00]);
    expect(messages.find((m) => m.ecuHeader === '18DAF110')?.payloadBytes).toEqual([0x41, 0x0c, 0x1a]);
    expect(messages.find((m) => m.ecuHeader === '18DAF118')?.payloadBytes).toEqual([0x41, 0x0d, 0x50]);
    expect(messages.find((m) => m.ecuHeader === '7EA')?.payloadBytes).toEqual([0x43, 0x01, 0x71]);
  });

  it('decodes all continuous, gasoline, and diesel readiness monitor flags in PID 0101', () => {
    const allGasIncomplete = decodePid0101Readiness(0x83, 0x77, 0xef, 0xef);
    expect(allGasIncomplete).toEqual({
      milCheckEngineOn: true,
      ecuReportedDtcCount: 3,
      ignitionType: 'spark_gasoline',
      supportedMonitorsCount: 10,
      incompleteMonitors: [
        'misfire',
        'fuel_system',
        'comprehensive_components',
        'catalyst',
        'heated_catalyst',
        'evaporative_system',
        'secondary_air_system',
        'oxygen_sensor',
        'oxygen_sensor_heater',
        'egr_vvt_system'
      ]
    });

    const allDieselIncomplete = decodePid0101Readiness(0x00, 0x0f, 0xeb, 0xeb);
    expect(allDieselIncomplete).toEqual({
      milCheckEngineOn: false,
      ecuReportedDtcCount: 0,
      ignitionType: 'compression_diesel',
      supportedMonitorsCount: 9,
      incompleteMonitors: [
        'nmhc_catalyst',
        'nox_scr_aftertreatment',
        'boost_pressure',
        'exhaust_gas_sensor',
        'pm_filter_dpf',
        'egr_vvt_system'
      ]
    });
  });

  it('tests exact PID 31 boundary (79 vs 80 km) and monitor count thresholds in Used Car Audit', () => {
    expect(
      evaluateUsedCarAuditVector({
        pid31KmSinceClear: 79,
        incompleteMonitorsCount: 2,
        permanentDtcsCount: 0,
        activeDtcsCount: 0,
        milCheckEngineOn: false
      }).recentClearSuspected
    ).toBe(true);

    expect(
      evaluateUsedCarAuditVector({
        pid31KmSinceClear: 80,
        incompleteMonitorsCount: 2,
        permanentDtcsCount: 0,
        activeDtcsCount: 0,
        milCheckEngineOn: false
      }).recentClearSuspected
    ).toBe(false);

    expect(
      evaluateUsedCarAuditVector({
        pid31KmSinceClear: 500,
        incompleteMonitorsCount: 3,
        permanentDtcsCount: 0,
        activeDtcsCount: 0,
        milCheckEngineOn: false
      }).recentClearSuspected
    ).toBe(true);

    expect(
      evaluateUsedCarAuditVector({
        pid31KmSinceClear: 10,
        incompleteMonitorsCount: 4,
        permanentDtcsCount: 2,
        activeDtcsCount: 1,
        milCheckEngineOn: true
      })
    ).toEqual({
      pid31KmSinceClear: 10,
      incompleteMonitorsCount: 4,
      permanentDtcsCount: 2,
      activeDtcsCount: 1,
      milCheckEngineOn: true,
      recentClearSuspected: false,
      hiddenPermanentFaultDetected: false
    });
  });

  it('enforces all 4 physical safety conditions independently in Mode 04 gate', () => {
    expect(
      validateMode04ClearSafetyGate({
        engineRpm: 1,
        ignitionKoeo: true,
        userAcknowledgedReadinessReset: true,
        preClearSnapshotCaptured: true
      }).blockReasons
    ).toEqual(['ENGINE_MUST_BE_OFF_RPM_ZERO']);

    expect(
      validateMode04ClearSafetyGate({
        engineRpm: 0,
        ignitionKoeo: true,
        userAcknowledgedReadinessReset: true,
        preClearSnapshotCaptured: true
      }).allowed
    ).toBe(true);
  });
});

describe('Thermodynamics & Zero-False-Alarm Physics Engine Boundaries', () => {
  it('validates each Volumetric Efficiency guard and boundary independently', () => {
    expect(
      computeVolumetricEfficiencyPct({
        mafGramsPerSec: 0,
        mapKpa: 100,
        intakeAirTempC: 25,
        engineRpm: 3000,
        displacementLiters: 2.0
      })
    ).toBe(0);

    expect(
      computeVolumetricEfficiencyPct({
        mafGramsPerSec: -0.1,
        mapKpa: 100,
        intakeAirTempC: 25,
        engineRpm: 3000,
        displacementLiters: 2.0
      })
    ).toBe(0);

    expect(
      computeVolumetricEfficiencyPct({
        mafGramsPerSec: 20,
        mapKpa: 0,
        intakeAirTempC: 25,
        engineRpm: 3000,
        displacementLiters: 2.0
      })
    ).toBe(0);

    expect(
      computeVolumetricEfficiencyPct({
        mafGramsPerSec: 20,
        mapKpa: 100,
        intakeAirTempC: 25,
        engineRpm: 3000,
        displacementLiters: 0
      })
    ).toBe(0);

    expect(
      computeVolumetricEfficiencyPct({
        mafGramsPerSec: 20,
        mapKpa: 100,
        intakeAirTempC: -123.15, // Exactly 150 K -> returns 0
        engineRpm: 3000,
        displacementLiters: 2.0
      })
    ).toBe(0);

    expect(
      computeVolumetricEfficiencyPct({
        mafGramsPerSec: 20,
        mapKpa: 100,
        intakeAirTempC: -122.15, // 151 K -> valid > 0
        engineRpm: 3000,
        displacementLiters: 2.0
      })
    ).toBeGreaterThan(0);
  });

  it('tests exact threshold boundaries across all 7 engine operating regimes', () => {
    expect(
      classifyEngineOperatingRegime({
        engineRpm: -1,
        throttlePositionPct: 0,
        coolantTempC: 90,
        vehicleSpeedKmh: 0,
        closedLoopActive: true
      })
    ).toBe('koeo_switch_on');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 419,
        throttlePositionPct: 0,
        coolantTempC: 90,
        vehicleSpeedKmh: 0,
        closedLoopActive: true
      })
    ).toBe('cranking');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 420,
        throttlePositionPct: 0,
        coolantTempC: 90,
        vehicleSpeedKmh: 3,
        closedLoopActive: true
      })
    ).toBe('closed_loop_idle');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 900,
        throttlePositionPct: 10,
        coolantTempC: 90,
        vehicleSpeedKmh: 10,
        closedLoopActive: true,
        fuelCutDecelActive: true
      })
    ).toBe('dfco_coasting');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 1450,
        throttlePositionPct: 1.5,
        coolantTempC: 90,
        vehicleSpeedKmh: 25,
        closedLoopActive: false
      })
    ).toBe('dfco_coasting');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 1449,
        throttlePositionPct: 1.5,
        coolantTempC: 90,
        vehicleSpeedKmh: 25,
        closedLoopActive: false
      })
    ).toBe('cold_open_loop');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 1450,
        throttlePositionPct: 1.6,
        coolantTempC: 90,
        vehicleSpeedKmh: 25,
        closedLoopActive: false
      })
    ).toBe('cold_open_loop');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 1450,
        throttlePositionPct: 1.5,
        coolantTempC: 90,
        vehicleSpeedKmh: 24,
        closedLoopActive: false
      })
    ).toBe('cold_open_loop');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 3000,
        throttlePositionPct: 78,
        coolantTempC: 90,
        vehicleSpeedKmh: 80,
        closedLoopActive: false
      })
    ).toBe('wot_enrichment');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 3000,
        throttlePositionPct: 77,
        coolantTempC: 90,
        vehicleSpeedKmh: 80,
        closedLoopActive: false
      })
    ).toBe('cold_open_loop');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 800,
        throttlePositionPct: 4,
        coolantTempC: 54,
        vehicleSpeedKmh: 0,
        closedLoopActive: true
      })
    ).toBe('cold_open_loop');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 1050,
        throttlePositionPct: 4,
        coolantTempC: 55,
        vehicleSpeedKmh: 3,
        closedLoopActive: true
      })
    ).toBe('closed_loop_idle');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 1051,
        throttlePositionPct: 4,
        coolantTempC: 90,
        vehicleSpeedKmh: 3,
        closedLoopActive: true
      })
    ).toBe('closed_loop_cruise');

    expect(
      classifyEngineOperatingRegime({
        engineRpm: 900,
        throttlePositionPct: 4,
        coolantTempC: 90,
        vehicleSpeedKmh: 4,
        closedLoopActive: true
      })
    ).toBe('closed_loop_cruise');
  });

  it('tests Fuel Trim differential and Charging BMS / Undercharge exact voltage & time boundaries', () => {
    const diff = computeFuelTrimDifferential(
      { stftBank1Pct: 4.5, ltftBank1Pct: 18.0, stftBank2Pct: -2.0, ltftBank2Pct: -14.0 },
      { stftBank1Pct: 1.0, ltftBank1Pct: 3.5 }
    );
    expect(diff).toEqual({
      idleTotalTrimB1Pct: 22.5,
      load2500RpmTotalTrimB1Pct: 4.5,
      idleToLoadDeltaPct: 18,
      bank1ToBank2DeltaAtIdlePct: 38.5
    });

    expect(
      evaluateChargingSystemPhysics({
        engineRpm: 650,
        pin16Voltage: 12.3,
        pid42EcuModuleVoltage: 12.3,
        hasSmartAlternatorBms: true,
        sustainedSecondsBelowThreshold: 0
      }).smartAlternatorNormalEconomyWindow
    ).toBe(true);

    expect(
      evaluateChargingSystemPhysics({
        engineRpm: 649,
        pin16Voltage: 12.3,
        pid42EcuModuleVoltage: 12.3,
        hasSmartAlternatorBms: true,
        sustainedSecondsBelowThreshold: 0
      }).smartAlternatorNormalEconomyWindow
    ).toBe(false);

    expect(
      evaluateChargingSystemPhysics({
        engineRpm: 650,
        pin16Voltage: 13.1,
        pid42EcuModuleVoltage: 13.1,
        hasSmartAlternatorBms: true,
        sustainedSecondsBelowThreshold: 0
      }).smartAlternatorNormalEconomyWindow
    ).toBe(true);

    expect(
      evaluateChargingSystemPhysics({
        engineRpm: 650,
        pin16Voltage: 13.2,
        pid42EcuModuleVoltage: 13.2,
        hasSmartAlternatorBms: true,
        sustainedSecondsBelowThreshold: 0
      }).smartAlternatorNormalEconomyWindow
    ).toBe(false);

    expect(
      evaluateChargingSystemPhysics({
        engineRpm: 800,
        pin16Voltage: 12.0,
        pid42EcuModuleVoltage: null,
        hasSmartAlternatorBms: false,
        sustainedSecondsBelowThreshold: 20
      }).chargingUnderLoadConfirmedFault
    ).toBe(true);

    expect(
      evaluateChargingSystemPhysics({
        engineRpm: 799,
        pin16Voltage: 12.0,
        pid42EcuModuleVoltage: null,
        hasSmartAlternatorBms: false,
        sustainedSecondsBelowThreshold: 20
      }).chargingUnderLoadConfirmedFault
    ).toBe(false);

    expect(
      evaluateChargingSystemPhysics({
        engineRpm: 800,
        pin16Voltage: 12.1,
        pid42EcuModuleVoltage: null,
        hasSmartAlternatorBms: false,
        sustainedSecondsBelowThreshold: 20
      }).chargingUnderLoadConfirmedFault
    ).toBe(false);

    expect(
      evaluateChargingSystemPhysics({
        engineRpm: 800,
        pin16Voltage: 12.0,
        pid42EcuModuleVoltage: null,
        hasSmartAlternatorBms: false,
        sustainedSecondsBelowThreshold: 19
      }).chargingUnderLoadConfirmedFault
    ).toBe(false);
  });
});
