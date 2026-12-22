import { asciiCodewordsOf, SHIFT1, tripletValuesOf, type TripletMode } from './characters.js';
import {
  byteAt,
  isAtEnd,
  LATCHES,
  remainingAfter,
  returnToAscii,
  selectMode,
  type EncoderState,
} from './encoder-state.js';

/** C40・Text・X12 から ASCII に戻るコード語。 */
const UNLATCH = 254;

/** C40・Text・X12 で、別の符号化に切り替えるまで（か、値の終わりまで）を表す。 */
export function encodeTriplets(state: EncoderState, mode: TripletMode): void {
  const values: number[] = [];
  while (!isAtEnd(state)) {
    const own = tripletValuesOf(byteAt(state), mode);
    if (own === undefined) {
      break;
    }
    if (values.length % 3 === 0 && endTripletsEarly(state, values, mode)) {
      return;
    }
    values.push(...own);
    state.index += 1;
  }
  // 3つにそろわない分の文字は、ASCII で表し直す。
  while (values.length % 3 !== 0) {
    state.index -= 1;
    values.length -= tripletValuesOf(byteAt(state), mode)?.length ?? 0;
  }
  state.codewords.push(...tripletCodewordsOf(values), UNLATCH);
  returnToAscii(state);
}

/** 値が3つずつそろった所で、別の符号化に切り替えるか、値の終わりまでを表す。続けるなら false。 */
function endTripletsEarly(
  state: EncoderState,
  values: readonly number[],
  mode: TripletMode,
): boolean {
  const next = values.length === 0 ? mode : selectMode(state);
  if (next !== mode) {
    state.codewords.push(...tripletCodewordsOf(values), UNLATCH);
    if (next !== 'ascii') {
      state.codewords.push(LATCHES[next]);
    }
    state.mode = next;
    return true;
  }
  const ending = tripletEndingOf(state, values, mode);
  if (ending === undefined) {
    return false;
  }
  state.codewords.push(...ending);
  state.index = state.message.length;
  return true;
}

/**
 * 残りが3文字以下で、シンボルの終わりにちょうど収まるときのコード語。シンボルが埋まるときは、ASCII に戻る
 * コード語を省ける。収まらなければ undefined。
 */
function tripletEndingOf(
  state: EncoderState,
  values: readonly number[],
  mode: TripletMode,
): readonly number[] | undefined {
  if (state.message.length - state.index > 3) {
    return undefined;
  }
  const own = [...state.message.subarray(state.index)].map((byte) => tripletValuesOf(byte, mode));
  if (own.includes(undefined)) {
    return undefined;
  }
  const rest = own.flatMap((item) => item ?? []);
  const remaining = remainingAfter(state.codewords.length + (values.length / 3) * 2);
  if (remaining === 2 && rest.length === 3) {
    return tripletCodewordsOf([...values, ...rest]);
  }
  if (remaining === 2 && rest.length === 2 && mode !== 'x12') {
    return tripletCodewordsOf([...values, ...rest, SHIFT1]);
  }
  if ((remaining === 1 || remaining === 2) && rest.length === 1) {
    const unlatch = remaining === 2 ? [UNLATCH] : [];
    return [...tripletCodewordsOf(values), ...unlatch, ...asciiCodewordsOf(byteAt(state))];
  }
  return undefined;
}

/** 3つずつの値を、2つずつのコード語に詰める。 */
function tripletCodewordsOf(values: readonly number[]): number[] {
  return Array.from({ length: values.length / 3 }, (_, group) => {
    const [first = 0, second = 0, third = 0] = values.slice(group * 3, group * 3 + 3);
    const packed = first * 1600 + second * 40 + third + 1;
    return [packed >> 8, packed & 0xff];
  }).flat();
}
