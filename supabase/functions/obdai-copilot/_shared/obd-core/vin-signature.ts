import type { Enums } from './database.types.ts';

export type IgnitionType = Enums<'ignition_type'>;

const VIN_TRANSLITERATION: Readonly<Record<string, number>> = {
  A: 1, B: 2, C: 3, D: 4, E: 5, F: 6, G: 7, H: 8,
  J: 1, K: 2, L: 3, M: 4, N: 5, P: 7, R: 9,
  S: 2, T: 3, U: 4, V: 5, W: 6, X: 7, Y: 8, Z: 9,
  '0': 0, '1': 1, '2': 2, '3': 3, '4': 4,
  '5': 5, '6': 6, '7': 7, '8': 8, '9': 9
};

const VIN_POSITION_WEIGHTS: readonly number[] = [
  8, 7, 6, 5, 4, 3, 2, 10, 0, 9, 8, 7, 6, 5, 4, 3, 2
];

export interface VinValidationResult {
  readonly isValid: boolean;
  readonly normalizedVin: string | null;
  readonly checkDigitValid: boolean;
  /**
   * Anonymized VIN descriptor: Positions 1..8 (WMI + VDS) + '_' + Position 10 (Model Year code).
   * Strips check digit (pos 9), plant (pos 11), and unique vehicle serial (pos 12..17)
   * so technical caches NEVER leak PII across tenants.
   */
  readonly wmiVdsDescriptor: string | null;
  readonly reasonCode: 'VALID' | 'INVALID_LENGTH' | 'FORBIDDEN_CHAR' | 'INVALID_ALPHANUMERIC';
}

export interface PowertrainSignatureInput {
  readonly make: string;
  readonly model: string;
  readonly modelYear: number;
  readonly engineCode?: string | null;
  readonly displacementLiters?: number | null;
  readonly ignitionType: IgnitionType;
}

function isAllowedVinChar(ch: string): boolean {
  return Object.prototype.hasOwnProperty.call(VIN_TRANSLITERATION, ch);
}

function isForbiddenIso3779Char(ch: string): boolean {
  return ch === 'I' || ch === 'O' || ch === 'Q';
}

export function computeIso3779CheckDigit(normalizedVin: string): string {
  let weightedSum = 0;
  for (let i = 0; i < 17; i += 1) {
    const ch = normalizedVin.charAt(i);
    const value = VIN_TRANSLITERATION[ch] ?? 0;
    const weight = VIN_POSITION_WEIGHTS[i] ?? 0;
    weightedSum += value * weight;
  }
  const remainder = weightedSum % 11;
  return remainder === 10 ? 'X' : String(remainder);
}

export function inspectVin(rawVin: string): VinValidationResult {
  const cleaned = rawVin.trim().toUpperCase();
  if (cleaned.length !== 17) {
    return {
      isValid: false,
      normalizedVin: null,
      checkDigitValid: false,
      wmiVdsDescriptor: null,
      reasonCode: 'INVALID_LENGTH'
    };
  }

  for (let i = 0; i < cleaned.length; i += 1) {
    const ch = cleaned.charAt(i);
    if (isForbiddenIso3779Char(ch)) {
      return {
        isValid: false,
        normalizedVin: null,
        checkDigitValid: false,
        wmiVdsDescriptor: null,
        reasonCode: 'FORBIDDEN_CHAR'
      };
    }
    if (!isAllowedVinChar(ch)) {
      return {
        isValid: false,
        normalizedVin: null,
        checkDigitValid: false,
        wmiVdsDescriptor: null,
        reasonCode: 'INVALID_ALPHANUMERIC'
      };
    }
  }

  const expectedCheck = computeIso3779CheckDigit(cleaned);
  const checkDigitValid = cleaned.charAt(8) === expectedCheck;
  const wmiVdsDescriptor = `${cleaned.slice(0, 8)}_${cleaned.charAt(9)}`;

  return {
    isValid: true,
    normalizedVin: cleaned,
    checkDigitValid,
    wmiVdsDescriptor,
    reasonCode: 'VALID'
  };
}

function sanitizeToken(input: string): string {
  const upper = input.trim().toUpperCase();
  let out = '';
  let lastWasSeparator = false;
  for (let i = 0; i < upper.length; i += 1) {
    const code = upper.charCodeAt(i);
    const isAlphaNum =
      (code >= 48 && code <= 57) ||
      (code >= 65 && code <= 90) ||
      code === 46; // '.' for liters like 1.6
    if (isAlphaNum) {
      out += upper.charAt(i);
      lastWasSeparator = false;
    } else if (!lastWasSeparator && out.length > 0) {
      out += '_';
      lastWasSeparator = true;
    }
  }
  return out.endsWith('_') ? out.slice(0, -1) : out;
}

export function buildCanonicalPowertrainSignature(input: PowertrainSignatureInput): string {
  if (input.modelYear < 1980 || input.modelYear > 2100 || !Number.isInteger(input.modelYear)) {
    throw new RangeError(`Invalid modelYear: ${input.modelYear}`);
  }
  const make = sanitizeToken(input.make);
  const model = sanitizeToken(input.model);
  if (make.length === 0 || model.length === 0) {
    throw new Error('Make and model are required for canonical powertrain signature');
  }

  const engine = input.engineCode ? sanitizeToken(input.engineCode) : 'STD';
  const disp =
    typeof input.displacementLiters === 'number' && input.displacementLiters > 0
      ? `${input.displacementLiters.toFixed(1)}L`
      : 'NA';

  return `${make}:${model}:${input.modelYear}:${engine}:${disp}:${input.ignitionType.toUpperCase()}`;
}
