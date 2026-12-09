/**
 * 数を、倍精度の誤差を持ち込まずに足す。合計（$list・$page の sum・carriedSum）に使う。
 *
 * 倍精度のまま順に足すと、0.7 + 0.105 が 0.8049999999999999 になり、小数2桁の書式で 0.81 でなく 0.80 と表示される。
 * そこで各値を、その数の最も短い10進の表記（String(n)。0.105 なら 0.105）の値として整数（BigInt）で正確に足し、
 * 和を1回だけ最も近い数に丸める。Java の ValueResolver・RunningTotals も、同じ10進の値（ScalarValues.toDecimal）を
 * BigDecimal で足すので、両方で同じ数になる。正確な足し算は順序によらないので、どの順に足しても同じ結果になる。
 */

/** 10進の値（係数 × 10^指数）。係数が整数なので、足し算に誤差が出ない。 */
export interface Decimal {
  readonly coefficient: bigint;
  readonly exponent: number;
}

export const DECIMAL_ZERO: Decimal = { coefficient: 0n, exponent: 0 };

/** String(n) の形：符号・整数部・小数部・指数（1e-7・1.5e+21）。 */
const NUMBER_TEXT = /^(-?)(\d+)(?:\.(\d+))?(?:e([+-]\d+))?$/;

/**
 * 数の並びの和を、各値の最も短い10進の表記の値として正確に求め、その和に最も近い数を返す。
 *
 * @param values 有限の数の並び
 * @returns 10進の和に最も近い数。並びが空なら 0
 * @throws RangeError 有限の数でない値があるとき（呼び出し側の誤り）
 *
 * @example sumDecimals([0.7, 0.105]) // 0.805（順に足すと 0.8049999999999999）
 * @example sumDecimals([0.1, 0.2, -0.3]) // 0（順に足すと 5.551115123125783e-17）
 */
export function sumDecimals(values: Iterable<number>): number {
  let total = DECIMAL_ZERO;
  for (const value of values) {
    total = addDecimals(total, decimalOf(value));
  }
  return decimalToNumber(total);
}

/**
 * 数を、その最も短い10進の表記（String(n)）の値にする。
 *
 * @throws RangeError 有限の数でないとき（呼び出し側の誤り）
 * @example decimalOf(0.105) // { coefficient: 105n, exponent: -3 }
 * @example decimalOf(1.5e-7) // { coefficient: 15n, exponent: -8 }
 */
export function decimalOf(value: number): Decimal {
  const match = NUMBER_TEXT.exec(String(value));
  if (match === null) {
    throw new RangeError(`有限の数ではありません: ${String(value)}`);
  }
  const [, sign = '', integerDigits = '', fractionDigits = '', exponent = '0'] = match;
  return {
    coefficient: BigInt(`${sign}${integerDigits}${fractionDigits}`),
    exponent: Number(exponent) - fractionDigits.length,
  };
}

/**
 * 2つの10進の値を正確に足す。指数の小さいほうにそろえる。
 *
 * @example addDecimals(decimalOf(0.7), decimalOf(0.105)) // { coefficient: 805n, exponent: -3 }
 */
export function addDecimals(left: Decimal, right: Decimal): Decimal {
  if (left.exponent > right.exponent) {
    return addDecimals(right, left);
  }
  const scale = 10n ** BigInt(right.exponent - left.exponent);
  return { coefficient: left.coefficient + right.coefficient * scale, exponent: left.exponent };
}

/**
 * 10進の値に最も近い数にする。Number は10進の文字列を最も近い数に丸めて読む（仕様は20桁を超える表記の丸めを
 * 実装に任せるが、V8 などは正しく丸める。Java の Double.parseDouble と同じ結果）。係数が 0 なら +0（-0 にしない）。
 *
 * @example decimalToNumber({ coefficient: 805n, exponent: -3 }) // 0.805
 */
export function decimalToNumber(decimal: Decimal): number {
  return Number(`${decimal.coefficient}e${decimal.exponent}`);
}
