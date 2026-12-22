import {
  isDigit,
  isExtended,
  isNative,
  isX12Separator,
  type DataMatrixMode,
} from './characters.js';

/**
 * 先の文字を読み、DataMatrix のコード語が短くなる符号化を選ぶ（ISO/IEC 16022 の付属書 P の考え方）。
 * Java の DataMatrixEncoder と同じ図柄にするため、判定の順と丸めは BWIPP の datamatrix（lookup）から
 * 移した（ライセンスは THIRD-PARTY-NOTICES.md）。
 */

/** 符号化ごとの、コード語の数の見積もり。 */
type Costs = Readonly<Record<DataMatrixMode, number>>;

/** 見積もりを始めてから、途中で決めてよくなるまでの文字数。 */
const MIN_LOOKAHEAD = 5;

/** ASCII から始めるときの見積もりの初めの値。 */
const COSTS_FROM_ASCII: Costs = { ascii: 0, c40: 1, text: 1, x12: 1, edifact: 1, base256: 1.25 };
/** ほかの符号化から始めるときの初めの値。ASCII に戻る分の1を足してある。 */
const COSTS_FROM_OTHERS: Costs = { ascii: 1, c40: 2, text: 2, x12: 2, edifact: 2, base256: 2.25 };

// 3分の1の倍数は、BWIPP（bwip-js）の単精度の10進表記と同じ値にする。違う値にすると、見積もりが
// 並んだときの選び方が Java と変わる。
const TWO_THIRDS = 0.6666667;
const FOUR_THIRDS = 1.3333334;
const EIGHT_THIRDS = 2.6666667;
const TEN_THIRDS = 3.3333334;
const THIRTEEN_THIRDS = 4.3333334;

/** 文字の種類（基本の表にある・ASCII 以外・そのほか）ごとの、1文字で増えるコード語の数。 */
interface CostPerCharacter {
  readonly native: number;
  readonly extended: number;
  readonly other: number;
}
const SHIFTED_COST: CostPerCharacter = {
  native: TWO_THIRDS,
  extended: EIGHT_THIRDS,
  other: FOUR_THIRDS,
};
const COST_PER_CHARACTER = {
  c40: SHIFTED_COST,
  text: SHIFTED_COST,
  x12: { native: TWO_THIRDS, extended: THIRTEEN_THIRDS, other: TEN_THIRDS },
  edifact: { native: 3 / 4, extended: 17 / 4, other: 13 / 4 },
} as const satisfies Record<string, CostPerCharacter>;

/**
 * index から先の文字に使う符号化を選ぶ。
 *
 * @param mode 今の符号化。切り替えに要るコード語を見積もりに入れるために使う
 */
export function selectDataMatrixMode(
  message: Uint8Array,
  index: number,
  mode: DataMatrixMode,
): DataMatrixMode {
  const initial = mode === 'ascii' ? COSTS_FROM_ASCII : COSTS_FROM_OTHERS;
  let costs: Costs = { ...initial, [mode]: 0 };
  for (let next = index; next < message.length; next++) {
    costs = addCharacter(costs, message[next] ?? 0);
    if (next - index + 1 >= MIN_LOOKAHEAD) {
      const selected = selectEarly(costs, message, next + 1);
      if (selected !== undefined) {
        return selected;
      }
    }
  }
  return selectAtEnd(costs);
}

function addCharacter(costs: Costs, byte: number): Costs {
  return {
    ascii: isDigit(byte)
      ? costs.ascii + 1 / 2
      : Math.ceil(costs.ascii) + (isExtended(byte) ? 2 : 1),
    c40: addCost(costs, 'c40', byte),
    text: addCost(costs, 'text', byte),
    x12: addCost(costs, 'x12', byte),
    edifact: addCost(costs, 'edifact', byte),
    base256: costs.base256 + 1,
  };
}

/** 足すたびに単精度に丸める。BWIPP（PostScript の実数）と、見積もりが並ぶかどうかをそろえるため。 */
function addCost(costs: Costs, mode: keyof typeof COST_PER_CHARACTER, byte: number): number {
  const { native, extended, other } = COST_PER_CHARACTER[mode];
  const added = isNative[mode](byte) ? native : isExtended(byte) ? extended : other;
  return Math.fround(costs[mode] + added);
}

/** cost が、ほかの符号化（others）のどの見積もりよりも小さいか。 */
function isLessThanAll(cost: number, costs: Costs, others: readonly DataMatrixMode[]): boolean {
  return others.every((other) => cost < costs[other]);
}

/** 差が開いて、終わりまで読まなくても決められるときの符号化。決められなければ undefined。 */
function selectEarly(
  costs: Costs,
  message: Uint8Array,
  nextIndex: number,
): DataMatrixMode | undefined {
  const { ascii, c40, text, x12, edifact, base256 } = costs;
  if (ascii + 1 <= Math.min(c40, text, x12, edifact, base256)) {
    return 'ascii';
  }
  if (
    base256 + 1 <= ascii ||
    isLessThanAll(base256 + 1, costs, ['c40', 'text', 'x12', 'edifact'])
  ) {
    return 'base256';
  }
  if (isLessThanAll(edifact + 1, costs, ['ascii', 'c40', 'text', 'x12', 'base256'])) {
    return 'edifact';
  }
  if (isLessThanAll(text + 1, costs, ['ascii', 'c40', 'x12', 'edifact', 'base256'])) {
    return 'text';
  }
  if (isLessThanAll(x12 + 1, costs, ['ascii', 'c40', 'text', 'edifact', 'base256'])) {
    return 'x12';
  }
  if (isLessThanAll(c40 + 1, costs, ['ascii', 'text', 'edifact', 'base256']) && c40 <= x12) {
    return c40 === x12 && hasX12SeparatorFirst(message, nextIndex) ? 'x12' : 'c40';
  }
  return undefined;
}

/** 値の終わりまで見積もったときの符号化。 */
function selectAtEnd(costs: Costs): DataMatrixMode {
  const rounded: Costs = {
    ascii: Math.ceil(costs.ascii),
    c40: Math.ceil(costs.c40),
    text: Math.ceil(costs.text),
    x12: Math.ceil(costs.x12),
    edifact: Math.ceil(costs.edifact),
    base256: Math.ceil(costs.base256),
  };
  const smallest = Math.min(...Object.values(rounded));
  if (rounded.ascii === smallest) {
    return 'ascii';
  }
  // 並んだときは C40 にする（C40 だけは、ほかより小さくなくてもよい）。
  const candidates = (['base256', 'edifact', 'text', 'x12'] as const).filter(
    (mode) => rounded[mode] === smallest,
  );
  const [only] = candidates;
  return only !== undefined && candidates.length === 1 && rounded.c40 > smallest ? only : 'c40';
}

/** 先の文字で、X12 で表せない文字より前に X12 の区切り文字があるか。 */
function hasX12SeparatorFirst(message: Uint8Array, index: number): boolean {
  const first = message.subarray(index).find((byte) => isX12Separator(byte) || !isNative.x12(byte));
  return first !== undefined && isX12Separator(first);
}
