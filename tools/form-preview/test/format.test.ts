import { describe, expect, it } from 'vitest';
import { formatBoxMm, formatBoxMmShort, formatGeometry, formatMm } from '../src/inspect/format.js';
import { fontNameOf } from '../src/inspect/labels.js';

describe('formatMm', () => {
  it('小数1桁にする', () => {
    expect(formatMm(10)).toBe('10.0');
    expect(formatMm(5.26)).toBe('5.3');
    expect(formatMm(0.04)).toBe('0.0');
  });
});

describe('formatBoxMmShort・formatBoxMm', () => {
  const box = { x: 10, y: 5.26, width: 40, height: 6.04 };

  it('部品の一覧には、位置と大きさを短く出す', () => {
    expect(formatBoxMmShort(box)).toBe('10.0, 5.3 / 40.0×6.0');
  });

  it('部品の詳しい情報には、左上・幅・高さを添えて出す', () => {
    expect(formatBoxMm(box)).toBe('左上 10.0, 5.3 / 幅 40.0 × 高さ 6.0');
  });
});

describe('formatGeometry', () => {
  it('書いた項目だけを、定義の値のまま決まった順に並べる', () => {
    expect(formatGeometry({ widthMm: 49.5, xMm: 17, yMm: 10 })).toBe('x 17 / y 10 / 幅 49.5');
    expect(formatGeometry({ weight: 2 })).toBe('比率 2');
  });

  it('何も書いていなければ空', () => {
    expect(formatGeometry({})).toBe('');
  });
});

describe('fontNameOf', () => {
  it('書体の表示名', () => {
    expect(fontNameOf('gothic')).toBe('BIZ UDGothic');
    expect(fontNameOf('rounded')).toBe('Zen Maru Gothic');
  });
});
