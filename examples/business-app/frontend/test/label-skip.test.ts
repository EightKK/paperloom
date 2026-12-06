import type { FormDefinition } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { labelSkipOf } from '../src/samples/label-skip.js';

/**
 * ラベル用紙の使用済みの面の数。入力欄には負の数や小数も入るが、ブラウザの描画とサーバの PDF には
 * 同じ 0 以上の整数を渡す（サーバは負の数や小数を受け付けない）。
 */

/** 3列×4行（12面）のラベル用紙の帳票定義。使うのは pagination だけ。 */
const LABEL_SHEET = {
  pagination: { mode: 'labelSheet', columns: 3, rows: 4 },
} as unknown as FormDefinition;
const FLOW = { pagination: { mode: 'flow' } } as unknown as FormDefinition;

describe('使用済みの面の数', () => {
  it('負の数は 0 にする', () => {
    expect(labelSkipOf(-1, LABEL_SHEET)).toBe(0);
    expect(labelSkipOf(-0.5, LABEL_SHEET)).toBe(0);
  });

  it('小数は切り捨てる', () => {
    expect(labelSkipOf(2.7, LABEL_SHEET)).toBe(2);
  });

  it('数でない値は 0 にする', () => {
    expect(labelSkipOf(Number.NaN, LABEL_SHEET)).toBe(0);
    expect(labelSkipOf(Number.POSITIVE_INFINITY, LABEL_SHEET)).toBe(0);
  });

  it('1枚の面の数より少ない数にする（描画とサーバも同じように扱う）', () => {
    expect(labelSkipOf(11, LABEL_SHEET)).toBe(11);
    expect(labelSkipOf(12, LABEL_SHEET)).toBe(11);
    expect(labelSkipOf(1e12, LABEL_SHEET)).toBe(11);
  });

  it('ラベル用紙でない帳票では 0', () => {
    expect(labelSkipOf(3, FLOW)).toBe(0);
    expect(labelSkipOf(3, undefined)).toBe(0);
  });
});
