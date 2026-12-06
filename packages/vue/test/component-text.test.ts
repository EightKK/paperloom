import type { RenderScope, Watermark } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { watermarkTextOf } from '../src/values/component-text.js';

/** 透かしの文言。複写式の部（$copy）ごとに文言や表示を変えられる。 */
const SCOPE: RenderScope = {
  values: { status: '再発行', count: 0 },
  lists: {},
  texts: {},
  record: { number: 1, count: 1 },
  page: undefined,
  copy: { id: 'office', label: '控', number: 1, count: 3 },
};

describe('透かしの文言', () => {
  it('固定の文言（text）はそのまま出す', () => {
    expect(watermarkTextOf({ text: 'サンプル' } as Watermark, SCOPE)).toBe('サンプル');
  });

  it('参照（field）の値を書式なしで文字にする', () => {
    expect(watermarkTextOf({ field: '$copy.label' } as Watermark, SCOPE)).toBe('控');
    expect(watermarkTextOf({ field: 'count' } as Watermark, SCOPE)).toBe('0');
  });

  it('when を満たさないとき、値がないときは空文字（描かない）', () => {
    const notOffice = {
      field: 'status',
      when: { field: '$copy.id', equals: 'customer' },
    } as Watermark;
    expect(watermarkTextOf(notOffice, SCOPE)).toBe('');
    expect(watermarkTextOf({ field: 'missing' } as Watermark, SCOPE)).toBe('');
  });

  it('when を満たすときは文言を出す', () => {
    const office = { field: 'status', when: { field: '$copy.id', equals: 'office' } } as Watermark;
    expect(watermarkTextOf(office, SCOPE)).toBe('再発行');
  });
});
