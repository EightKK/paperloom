/**
 * DataMatrix の符号化ごとの、表せる文字と文字の値（ISO/IEC 16022）。BWIPP の datamatrix の表から移した
 * （ライセンスは THIRD-PARTY-NOTICES.md）。値は UTF-8 のバイト（0〜255）で受け取る。
 */

/** 符号化の種類。短くなるものを、値の途中で切り替えて使う。 */
export type DataMatrixMode = 'ascii' | 'c40' | 'text' | 'x12' | 'edifact' | 'base256';

/** 3つの値を2つのコード語に詰める符号化。 */
export type TripletMode = 'c40' | 'text' | 'x12';

/** ASCII（7ビット）の最後の文字。これより大きいバイトは、上位シフトを付けて表す。 */
const LAST_ASCII = 127;
/** 上位シフトを付けたバイトから引く数。 */
const UPPER_SHIFT_OFFSET = 128;
const UPPER_SHIFT_CODEWORD = 235;

/** C40・Text で、基本の表にない文字の前に置く値（シフト1〜3）。 */
export const SHIFT1 = 0;
const SHIFT2 = 1;
const SHIFT3 = 2;
/** シフト2の表の中の、上位シフトの番号。 */
const UPPER_SHIFT_IN_SHIFT2 = 30;

const SPACE = 0x20;
const SPACE_VALUE = 3;
/** 数字・英字の文字コードと、C40・Text・X12 の値（数字は 4〜13、英字は 14〜39）との差。 */
const DIGIT_OFFSET = 44;
const UPPER_CASE_OFFSET = 51;
const LOWER_CASE_OFFSET = 83;

/** X12 の区切り文字（CR・*・>）。値は並びの順に 0・1・2。 */
const X12_SEPARATORS: readonly number[] = [0x0d, 0x2a, 0x3e];

function isBetween(byte: number, first: number, last: number): boolean {
  return byte >= first && byte <= last;
}

export function isDigit(byte: number): boolean {
  return isBetween(byte, 0x30, 0x39);
}

function isUpperCase(byte: number): boolean {
  return isBetween(byte, 0x41, 0x5a);
}

function isLowerCase(byte: number): boolean {
  return isBetween(byte, 0x61, 0x7a);
}

export function isExtended(byte: number): boolean {
  return byte > LAST_ASCII;
}

export function isX12Separator(byte: number): boolean {
  return X12_SEPARATORS.includes(byte);
}

/** 符号化の基本の表にある文字か（シフトを付けずに表せる文字）。 */
export const isNative = {
  c40: (byte: number): boolean => byte === SPACE || isDigit(byte) || isUpperCase(byte),
  text: (byte: number): boolean => byte === SPACE || isDigit(byte) || isLowerCase(byte),
  x12: (byte: number): boolean => isNative.c40(byte) || isX12Separator(byte),
  edifact: (byte: number): boolean => isBetween(byte, 0x20, 0x5e),
} as const;

/** ASCII の1文字分のコード語。 */
export function asciiCodewordsOf(byte: number): readonly number[] {
  return isExtended(byte) ? [UPPER_SHIFT_CODEWORD, byte - UPPER_SHIFT_OFFSET + 1] : [byte + 1];
}

/** EDIFACT の1文字分の値（6ビット）。 */
export function edifactValueOf(byte: number): number {
  return byte % 64;
}

/** C40・Text・X12 の1文字分の値。X12 で表せない文字は undefined（C40 と Text はどの文字も表せる）。 */
export function tripletValuesOf(byte: number, mode: TripletMode): readonly number[] | undefined {
  if (mode === 'x12' && !isNative.x12(byte)) {
    return undefined;
  }
  if (mode === 'x12' && isX12Separator(byte)) {
    return [X12_SEPARATORS.indexOf(byte)];
  }
  return shiftedValuesOf(byte, mode === 'text');
}

function shiftedValuesOf(byte: number, isText: boolean): readonly number[] {
  if (isExtended(byte)) {
    return [SHIFT2, UPPER_SHIFT_IN_SHIFT2, ...shiftedValuesOf(byte - UPPER_SHIFT_OFFSET, isText)];
  }
  if (byte === SPACE) {
    return [SPACE_VALUE];
  }
  if (isDigit(byte)) {
    return [byte - DIGIT_OFFSET];
  }
  if (isText ? isLowerCase(byte) : isUpperCase(byte)) {
    return [byte - (isText ? LOWER_CASE_OFFSET : UPPER_CASE_OFFSET)];
  }
  if (byte < SPACE) {
    return [SHIFT1, byte];
  }
  return symbolOrOtherCaseOf(byte);
}

/** 記号（シフト2）と、基本の表にない側の英字など（シフト3）の値。 */
function symbolOrOtherCaseOf(byte: number): readonly number[] {
  if (isBetween(byte, 0x21, 0x2f)) {
    return [SHIFT2, byte - 0x21];
  }
  if (isBetween(byte, 0x3a, 0x40)) {
    return [SHIFT2, byte - 0x3a + 15];
  }
  if (isBetween(byte, 0x5b, 0x5f)) {
    return [SHIFT2, byte - 0x5b + 22];
  }
  // 大文字・小文字のどちらも、シフト3では文字コードの下の5ビットになる。
  return [SHIFT3, byte % 32];
}
