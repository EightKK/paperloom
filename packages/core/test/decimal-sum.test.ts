import { describe, expect, it } from 'vitest';
import { addDecimals, decimalOf, sumDecimals } from '../src/values/decimal-sum.js';

describe('10進の値としての合計（sumDecimals）', () => {
  it('各値を書いたとおりの10進の値として足し、和を1回だけ丸める', () => {
    // 倍精度のまま足すと 0.8049999999999999・0.30000000000000004 になる。
    expect(sumDecimals([0.7, 0.105])).toBe(0.805);
    expect(sumDecimals([0.1, 0.2])).toBe(0.3);
    expect(sumDecimals([-0.7, -0.105])).toBe(-0.805);
  });

  it('打ち消し合うと 0（-0 ではない）になる', () => {
    expect(Object.is(sumDecimals([0.1, 0.2, -0.3]), 0)).toBe(true);
    expect(Object.is(sumDecimals([-0.1, -0.2, 0.3]), 0)).toBe(true);
    expect(Object.is(sumDecimals([-0]), 0)).toBe(true);
  });

  it('空なら 0', () => {
    expect(sumDecimals([])).toBe(0);
  });

  it('指数の形（1e-7・1e+21）の値も10進の値として足す', () => {
    expect(sumDecimals([1e-7, 0.1])).toBe(0.1000001);
    expect(sumDecimals([1e-7, 4e-7, 0.000002])).toBe(0.0000025);
    expect(sumDecimals([-1.5e-7, 1e-7])).toBe(-5e-8);
    expect(sumDecimals([1e21, 1e21])).toBe(2e21);
    expect(sumDecimals([1.5e21, 1e-7])).toBe(1.5e21);
  });

  it('2^53 - 1 に近い整数も、途中で丸めずに和を1回だけ丸める', () => {
    // 倍精度のまま足すと、9007199254740992 に 1 を足しても 9007199254740992 のまま。
    expect(sumDecimals([Number.MAX_SAFE_INTEGER, 1, 1, 1])).toBe(9007199254740994);
    expect(sumDecimals([Number.MAX_SAFE_INTEGER, 0.5, -0.5])).toBe(Number.MAX_SAFE_INTEGER);
    expect(sumDecimals([-Number.MAX_SAFE_INTEGER, -1, -1, -1])).toBe(-9007199254740994);
  });

  it('足す順によらず同じ値になる', () => {
    const values = [0.1, 0.7, 0.105, 1e-7, 123456.789, -0.3, 2.5e-8];
    expect(sumDecimals([...values].reverse())).toBe(sumDecimals(values));
  });

  it('有限の数でない値は呼び出し側の誤りとして例外にする', () => {
    expect(() => sumDecimals([1, Number.NaN])).toThrow(RangeError);
    expect(() => sumDecimals([Number.POSITIVE_INFINITY])).toThrow(RangeError);
  });
});

describe('数の10進の値（decimalOf・addDecimals）', () => {
  it('String(n) の桁を係数と指数に分ける', () => {
    expect(decimalOf(0.105)).toEqual({ coefficient: 105n, exponent: -3 });
    expect(decimalOf(-12.5)).toEqual({ coefficient: -125n, exponent: -1 });
    expect(decimalOf(1250)).toEqual({ coefficient: 1250n, exponent: 0 });
    expect(decimalOf(1.5e-7)).toEqual({ coefficient: 15n, exponent: -8 });
    expect(decimalOf(-2e-7)).toEqual({ coefficient: -2n, exponent: -7 });
    expect(decimalOf(1e21)).toEqual({ coefficient: 1n, exponent: 21 });
    expect(decimalOf(1.25e22)).toEqual({ coefficient: 125n, exponent: 20 });
    expect(decimalOf(0)).toEqual({ coefficient: 0n, exponent: 0 });
  });

  it('指数の小さいほうにそろえて足す', () => {
    expect(addDecimals(decimalOf(0.7), decimalOf(0.105))).toEqual({
      coefficient: 805n,
      exponent: -3,
    });
    expect(addDecimals(decimalOf(1e21), decimalOf(0.5))).toEqual({
      coefficient: 10000000000000000000005n,
      exponent: -1,
    });
  });
});
