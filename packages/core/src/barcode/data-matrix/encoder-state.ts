import { asciiCodewordsOf, isDigit, type DataMatrixMode } from './characters.js';
import { selectDataMatrixMode } from './select-mode.js';

/** 符号化の途中の状態。 */
export interface EncoderState {
  readonly message: Uint8Array;
  readonly codewords: number[];
  /** 次に符号化するバイトの位置。 */
  index: number;
  mode: DataMatrixMode;
}

/** 正方形のシンボルに入るデータのコード語の数（小さい順。10×10〜144×144）。 */
const CAPACITIES: readonly number[] = [
  3, 5, 8, 12, 18, 22, 30, 36, 44, 62, 86, 114, 144, 174, 204, 280, 368, 456, 576, 696, 816, 1050,
  1304, 1558,
];
export const MAX_CODEWORDS = 1558;

/** ASCII から、ほかの符号化に切り替えるコード語。 */
export const LATCHES: Readonly<Record<Exclude<DataMatrixMode, 'ascii'>, number>> = {
  c40: 230,
  base256: 231,
  x12: 238,
  text: 239,
  edifact: 240,
};

/** 数字2桁を1つのコード語にするときに足す数。 */
const DIGIT_PAIR_OFFSET = 130;

/** 今の位置から offset だけ先のバイト。 */
export function byteAt(state: EncoderState, offset = 0): number {
  return state.message[state.index + offset] ?? 0;
}

export function isAtEnd(state: EncoderState): boolean {
  return state.index >= state.message.length;
}

export function selectMode(state: EncoderState): DataMatrixMode {
  return selectDataMatrixMode(state.message, state.index, state.mode);
}

/**
 * コード語が count 個のとき、少なくともあと1つ入る最も小さいシンボルに残る数。どのシンボルにも入らない
 * ときは 0（値の全体も入らないので、長さは最後に確かめる）。
 */
export function remainingAfter(count: number): number {
  const capacity = CAPACITIES.find((candidate) => candidate > count);
  return capacity === undefined ? 0 : capacity - count;
}

export function hasDigitPair(state: EncoderState): boolean {
  return isDigit(byteAt(state)) && isDigit(byteAt(state, 1));
}

/** 1文字（数字が続けば2桁）を ASCII で表す。 */
export function pushAscii(state: EncoderState): void {
  if (hasDigitPair(state)) {
    const pair = String.fromCharCode(byteAt(state), byteAt(state, 1));
    state.codewords.push(DIGIT_PAIR_OFFSET + Number(pair));
    state.index += 2;
    return;
  }
  state.codewords.push(...asciiCodewordsOf(byteAt(state)));
  state.index += 1;
}

/** ASCII に戻す。戻った直後にまた切り替えてコード語を増やさないよう、続く1文字は ASCII で表す。 */
export function returnToAscii(state: EncoderState): void {
  state.mode = 'ascii';
  if (!isAtEnd(state)) {
    pushAscii(state);
  }
}
