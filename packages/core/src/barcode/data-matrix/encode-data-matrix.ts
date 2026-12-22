import { encodeBase256 } from './encode-base256.js';
import { encodeEdifact } from './encode-edifact.js';
import { encodeTriplets } from './encode-triplets.js';
import {
  hasDigitPair,
  LATCHES,
  MAX_CODEWORDS,
  pushAscii,
  selectMode,
  type EncoderState,
} from './encoder-state.js';

/**
 * DataMatrix のデータのコード語を作る。ASCII・C40・Text・X12・EDIFACT・Base256 の符号化を切り替えて短くする。
 *
 * bwip-js（BWIPP）の datamatrix は、Base256 に切り替えた直後に別の符号化を選び直すと、長さ 0 の Base256 を
 * 作ることがある（product1234検査 など）。長さ 0 は「シンボルの終わりまで」の意味なので、読み取ると埋め草までが
 * 値になる。そのためコード語はここで作り（Java の DataMatrixEncoder と同じ手順）、bwip-js には埋め草・
 * 誤り訂正・図柄だけを任せる。切り替えの手順は BWIPP から移した（ライセンスは THIRD-PARTY-NOTICES.md）。
 */

export type DataMatrixEncoding =
  | {
      readonly ok: true;
      /** 埋め草の前までのデータのコード語（0〜255）。 */
      readonly codewords: readonly number[];
    }
  | { readonly ok: false; readonly message: string };

/** 1つのコード語で表せるのは、数字2桁までなので、これより長い値は必ず入らない。 */
const MAX_BYTES = MAX_CODEWORDS * 2;

/**
 * 値（UTF-8 にする）を DataMatrix のデータのコード語にする。入りきらない長さなら ok: false と理由を返す。
 *
 * @example encodeDataMatrix('AB') // { ok: true, codewords: [66, 67] }
 */
export function encodeDataMatrix(value: string): DataMatrixEncoding {
  const message = new TextEncoder().encode(value);
  const state: EncoderState = { message, codewords: [], index: 0, mode: 'ascii' };
  while (message.length <= MAX_BYTES && state.index < message.length) {
    encodeSegment(state);
  }
  return message.length > MAX_BYTES || state.codewords.length > MAX_CODEWORDS
    ? { ok: false, message: 'DataMatrix に入りきらない長さの値です' }
    : { ok: true, codewords: state.codewords };
}

function encodeSegment(state: EncoderState): void {
  switch (state.mode) {
    case 'ascii':
      encodeAscii(state);
      break;
    case 'edifact':
      encodeEdifact(state);
      break;
    case 'base256':
      encodeBase256(state);
      break;
    default:
      encodeTriplets(state, state.mode);
  }
}

function encodeAscii(state: EncoderState): void {
  if (!hasDigitPair(state)) {
    const next = selectMode(state);
    if (next !== 'ascii') {
      state.codewords.push(LATCHES[next]);
      state.mode = next;
      return;
    }
  }
  pushAscii(state);
}
