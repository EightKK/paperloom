/**
 * 文字の枠に、全角・半角で何文字ぐらい入るかを見積もる。
 * 枠の大きさと1文字の幅は、描画した画面で測った値を受け取る（measure-sheet.ts）。
 * 書体ごとの文字の幅を表で持たず、実際に描いた書体で測るので、プロポーショナル書体でも目安になる。
 */

export interface TextBoxMetrics {
  /** 文字に使える幅（px）。 */
  readonly widthPx: number;
  /** 文字に使える高さ（px）。高さが決まっていない（流し込みで伸びる）なら undefined。 */
  readonly heightPx: number | undefined;
  /** 全角1文字の幅（px）。 */
  readonly fullWidthPx: number;
  /** 半角1文字（数字）の幅（px）。 */
  readonly halfWidthPx: number;
  /** 1行の高さ（px）。 */
  readonly lineHeightPx: number;
  /** 1行のまま収める（shrink・clip）か。 */
  readonly isSingleLine: boolean;
  /** 縦書きか。行の長さが高さ、行の並びが幅になる。 */
  readonly isVertical: boolean;
}

export interface TextCapacity {
  /** 1行に入る全角の文字数。 */
  readonly fullPerLine: number;
  /** 1行に入る半角（数字）の文字数。 */
  readonly halfPerLine: number;
  /** 入る行数。高さが決まっていなければ undefined。 */
  readonly lines: number | undefined;
}

/** 測った値の端数（サブピクセル）で、ちょうど入る文字数が1つ減らないようにするための余裕。 */
const ROUNDING_TOLERANCE = 0.02;

export function estimateCapacity(metrics: TextBoxMetrics): TextCapacity {
  const lineLengthPx = metrics.isVertical ? metrics.heightPx : metrics.widthPx;
  const stackLengthPx = metrics.isVertical ? metrics.widthPx : metrics.heightPx;
  return {
    fullPerLine: countFitting(lineLengthPx ?? 0, metrics.fullWidthPx),
    halfPerLine: countFitting(lineLengthPx ?? 0, metrics.halfWidthPx),
    lines: linesOf(metrics, stackLengthPx),
  };
}

function linesOf(metrics: TextBoxMetrics, stackLengthPx: number | undefined): number | undefined {
  if (metrics.isSingleLine) return 1;
  if (stackLengthPx === undefined) return undefined;
  // 1行も入らない高さでも、1行目は描かれる（はみ出して見える）ので 1 にする。
  return Math.max(1, countFitting(stackLengthPx, metrics.lineHeightPx));
}

function countFitting(lengthPx: number, unitPx: number): number {
  if (!(unitPx > 0) || !(lengthPx > 0)) return 0;
  return Math.floor(lengthPx / unitPx + ROUNDING_TOLERANCE);
}

/**
 * 見積もりを画面に出す文にする。
 *
 * @example formatCapacity({ fullPerLine: 12, halfPerLine: 24, lines: 2 }) // '全角12字×2行（半角24字/行）'
 */
export function formatCapacity(capacity: TextCapacity): string {
  const { fullPerLine, halfPerLine, lines } = capacity;
  if (lines === undefined) return `全角${fullPerLine}字/行（半角${halfPerLine}字/行・行数は可変）`;
  if (lines === 1) return `全角${fullPerLine}字（半角${halfPerLine}字）`;
  return `全角${fullPerLine}字×${lines}行（半角${halfPerLine}字/行）`;
}

/** 画面の枠に重ねる、短い見積もり。 */
export function formatCapacityShort(capacity: TextCapacity): string {
  const { fullPerLine, lines } = capacity;
  if (lines === undefined) return `全${fullPerLine}/行`;
  return lines === 1 ? `全${fullPerLine}字` : `全${fullPerLine}×${lines}行`;
}

export interface CharacterCount {
  readonly full: number;
  readonly half: number;
}

/** 半角とみなす文字（ASCII の印字できる文字と、半角カナ）。 */
const HALF_WIDTH = /^[ -~｡-ﾟ]$/u;

/** 文字列の全角・半角の文字数。改行は数えない。 */
export function countCharacters(text: string): CharacterCount {
  let full = 0;
  let half = 0;
  for (const character of text) {
    if (character === '\n' || character === '\r') continue;
    if (HALF_WIDTH.test(character)) half += 1;
    else full += 1;
  }
  return { full, half };
}

/** 文字数を画面に出す文にする。 */
export function formatCharacterCount(count: CharacterCount): string {
  const total = count.full + count.half;
  if (count.half === 0) return `${total}字（全角）`;
  if (count.full === 0) return `${total}字（半角）`;
  return `${total}字（全角${count.full}・半角${count.half}）`;
}
