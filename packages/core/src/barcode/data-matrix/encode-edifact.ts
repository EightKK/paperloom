import { asciiCodewordsOf, edifactValueOf, isNative } from './characters.js';
import {
  byteAt,
  isAtEnd,
  remainingAfter,
  returnToAscii,
  selectMode,
  type EncoderState,
} from './encoder-state.js';

/** EDIFACT から ASCII に戻る値（6ビット）。 */
const EDIFACT_UNLATCH = 31;

/** EDIFACT で、別の符号化に切り替えるまで（か、値の終わりまで）を表す。 */
export function encodeEdifact(state: EncoderState): void {
  const values: number[] = [];
  while (!isAtEnd(state) && isNative.edifact(byteAt(state))) {
    if (values.length % 4 === 0) {
      const ending = edifactEndingOf(state, values);
      if (ending !== undefined) {
        state.codewords.push(...ending);
        state.index = state.message.length;
        return;
      }
      if (selectMode(state) !== 'edifact') {
        break;
      }
    }
    values.push(edifactValueOf(byteAt(state)));
    state.index += 1;
  }
  // 値の終わりで、シンボルの残りが2つ以下のときだけ、ASCII に戻る値を省ける。
  const count = state.codewords.length + Math.floor(values.length / 4) * 3;
  const canOmitUnlatch =
    values.length % 4 === 0 && isAtEnd(state) && remainingAfter(count - 1) - 1 < 3;
  state.codewords.push(
    ...edifactCodewordsOf(canOmitUnlatch ? values : [...values, EDIFACT_UNLATCH]),
  );
  returnToAscii(state);
}

/** 残りが2文字以下で、シンボルの残り（1つか2つ）に ASCII のまま収まるときのコード語。 */
function edifactEndingOf(
  state: EncoderState,
  values: readonly number[],
): readonly number[] | undefined {
  if (state.message.length - state.index > 2) {
    return undefined;
  }
  const remaining = remainingAfter(state.codewords.length + (values.length / 4) * 3);
  const rest = [...state.message.subarray(state.index)].flatMap(asciiCodewordsOf);
  return remaining <= 2 && rest.length <= remaining
    ? [...edifactCodewordsOf(values), ...rest]
    : undefined;
}

/** 6ビットの値4つを、コード語3つに詰める。4つに足りない終わりは、使うコード語だけにする。 */
function edifactCodewordsOf(values: readonly number[]): number[] {
  const groups = Array.from({ length: Math.ceil(values.length / 4) }, (_, group) => {
    const [first = 0, second = 0, third = 0, fourth = 0] = values.slice(group * 4, group * 4 + 4);
    const packed = (first << 18) | (second << 12) | (third << 6) | fourth;
    return [packed >> 16, (packed >> 8) & 0xff, packed & 0xff];
  });
  return groups.flat().slice(0, Math.ceil((values.length * 3) / 4));
}
