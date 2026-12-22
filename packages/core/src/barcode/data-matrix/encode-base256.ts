import { byteAt, isAtEnd, remainingAfter, selectMode, type EncoderState } from './encoder-state.js';

/** Base256 の長さを1つのコード語で表せる上限。これ以上は2つで表す。 */
const LONG_BASE256 = 250;

/** 少なくとも1バイトを入れる（BWIPP はここで長さ 0 の Base256 を作ることがある）。 */
export function encodeBase256(state: EncoderState): void {
  const bytes: number[] = [];
  do {
    bytes.push(byteAt(state));
    state.index += 1;
  } while (!isAtEnd(state) && selectMode(state) === 'base256');

  const start = state.codewords.length;
  const fillsSymbol = isAtEnd(state) && remainingAfter(start + bytes.length) === 1;
  const values = [...base256LengthOf(bytes.length, fillsSymbol), ...bytes];
  // 同じ値が並んでも図柄が偏らないよう、位置で決まる数を足す（規格の 255 の擬似乱数化）。
  state.codewords.push(
    ...values.map((value, offset) => (value + (((start + offset + 1) * 149) % 255) + 1) % 256),
  );
  state.mode = 'ascii';
}

/** Base256 の長さのコード語。シンボルの終わりまで続くときは 0 と書く。 */
function base256LengthOf(length: number, fillsSymbol: boolean): readonly number[] {
  if (fillsSymbol) {
    return [0];
  }
  return length < LONG_BASE256
    ? [length]
    : [Math.floor(length / LONG_BASE256) + LONG_BASE256 - 1, length % LONG_BASE256];
}
