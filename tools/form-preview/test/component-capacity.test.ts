import { DEFAULTS } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import {
  cellCountOf,
  cellsCapacityOf,
  fixedTableCapacitiesOf,
  flowTableCapacitiesOf,
  textCapacitiesOf,
  type MeasureCharacterWidths,
  type MeasuredTextBox,
} from '../src/inspect/component-capacity.js';
import { CSS_PX_PER_MM, CSS_PX_PER_PT } from '../src/inspect/css-pixels.js';
import type { ColumnSummary } from '../src/inspect/describe-component.js';
import type { TextStyleSummary } from '../src/inspect/text-style-summary.js';

/**
 * 入る文字数の目安の決まり。1文字の幅は画面で測る代わりに、全角は文字の大きさと同じ、半角はその半分とする。
 * 7.5pt は 10px、行の高さ 1.2 で 1行 12px になる。
 */
const measured: { fontPx: number; isBold: boolean }[] = [];
const measure: MeasureCharacterWidths = (fontPx, isBold) => {
  measured.push({ fontPx, isBold });
  return { full: fontPx, half: fontPx / 2 };
};

const style: TextStyleSummary = {
  font: 'gothic',
  isFontSpecified: false,
  fontPt: 7.5,
  bold: false,
  fit: 'wrap',
  minFontPt: 3.75,
  align: 'left',
  lineHeight: 1.2,
  isVertical: false,
};

const box: MeasuredTextBox = { widthPx: 120, heightPx: 50, isOverflowChecked: false };

describe('CSS の px への換算', () => {
  it('1in = 96px = 25.4mm = 72pt', () => {
    expect(CSS_PX_PER_PT * 72).toBeCloseTo(96);
    expect(CSS_PX_PER_MM * 25.4).toBeCloseTo(96);
    expect(7.5 * CSS_PX_PER_PT).toBeCloseTo(10);
  });
});

describe('textCapacitiesOf', () => {
  it('高さを決めない折り返しの枠（stack の中）は、1行の文字数だけを出す', () => {
    expect(textCapacitiesOf(style, box, measure)).toEqual({
      capacity: { fullPerLine: 12, halfPerLine: 24, lines: undefined },
      shrinkCapacity: undefined,
    });
  });

  it('描画側がはみ出しを確かめる枠（高さが決まった枠）は、行数も出す', () => {
    const capacities = textCapacitiesOf(style, { ...box, isOverflowChecked: true }, measure);
    expect(capacities.capacity).toEqual({ fullPerLine: 12, halfPerLine: 24, lines: 4 });
  });

  it('shrink は1行で、縮小の下限の大きさでも数える', () => {
    measured.length = 0;
    const capacities = textCapacitiesOf({ ...style, fit: 'shrink', bold: true }, box, measure);
    expect(capacities).toEqual({
      capacity: { fullPerLine: 12, halfPerLine: 24, lines: 1 },
      shrinkCapacity: { fullPerLine: 24, halfPerLine: 48, lines: 1 },
    });
    // 太字は太字の幅で測る。
    expect(measured.map(({ isBold }) => isBold)).toEqual([true, true]);
  });

  it('clip は1行で、縮めないので下限での目安はない', () => {
    expect(textCapacitiesOf({ ...style, fit: 'clip' }, box, measure)).toEqual({
      capacity: { fullPerLine: 12, halfPerLine: 24, lines: 1 },
      shrinkCapacity: undefined,
    });
  });

  it('wrapShrink は、はみ出しを確かめない枠でも描いた枠の高さで行数を数える', () => {
    expect(textCapacitiesOf({ ...style, fit: 'wrapShrink' }, box, measure)).toEqual({
      capacity: { fullPerLine: 12, halfPerLine: 24, lines: 4 },
      shrinkCapacity: { fullPerLine: 24, halfPerLine: 48, lines: 8 },
    });
  });

  it('縦書きは、行の長さを高さ、行の並びを幅として数える', () => {
    const vertical = { ...style, isVertical: true };
    const tall = { widthPx: 25, heightPx: 100, isOverflowChecked: true };
    expect(textCapacitiesOf(vertical, tall, measure).capacity).toEqual({
      fullPerLine: 10,
      halfPerLine: 20,
      lines: 2,
    });
  });
});

describe('cellCountOf・cellsCapacityOf', () => {
  it('桁枠は枠の数だけ、全角・半角に関係なく1行に入る', () => {
    expect(cellCountOf({ json: { type: 'text', cells: { count: 8 } } })).toBe(8);
    expect(cellsCapacityOf(8)).toEqual({ fullPerLine: 8, halfPerLine: 8, lines: 1 });
  });

  it('桁枠でなければ undefined', () => {
    expect(cellCountOf({ json: { type: 'text' } })).toBeUndefined();
    expect(cellCountOf({ json: { type: 'text', cells: true } })).toBeUndefined();
  });
});

const column = (extra: Partial<ColumnSummary> = {}): ColumnSummary => ({
  header: '品名',
  field: 'name',
  label: '品名',
  width: '比率 1',
  widthMm: undefined,
  cellHeightMm: undefined,
  fit: 'wrap',
  barcode: undefined,
  isImage: false,
  ...extra,
});

describe('flowTableCapacitiesOf', () => {
  it('見出しのセルの幅で数え、セルは折り返すので行数は決めない', () => {
    const columns = [column(), column({ barcode: 'code128' }), column({ isImage: true }), column()];
    expect(flowTableCapacitiesOf(columns, style, [120, 50, 50], measure)).toEqual([
      { fullPerLine: 12, halfPerLine: 24, lines: undefined },
      // バーコード・画像の列と、見出しのセルがない列は数えない。
      undefined,
      undefined,
      undefined,
    ]);
  });
});

describe('fixedTableCapacitiesOf', () => {
  it('定義の widthMm からセルの内側の余白を除いた幅で、1行に収める文字数を数える', () => {
    // 内側の幅がちょうど 1in（96px）になる列。
    const widthMm = 25.4 + DEFAULTS.tableCellPaddingMm * 2;
    const columns = [
      column({ widthMm, fit: 'shrink' }),
      column({ widthMm, barcode: 'code128' }),
      column({ widthMm: undefined }),
    ];
    expect(fixedTableCapacitiesOf(columns, style, measure)).toEqual([
      { fullPerLine: 9, halfPerLine: 19, lines: 1 },
      undefined,
      undefined,
    ]);
  });

  it('wrapShrink の列は、text の wrapShrink と同じくセルの高さを行の高さで割って行数を数える', () => {
    const widthMm = 25.4 + DEFAULTS.tableCellPaddingMm * 2;
    // セルの高さ 1in（96px）を、1行 12px（7.5pt × 1.2）で割ると8行。
    const columns = [
      column({ widthMm, cellHeightMm: 25.4, fit: 'wrapShrink' }),
      column({ widthMm, cellHeightMm: 25.4, fit: 'shrink' }),
      column({ widthMm, cellHeightMm: 25.4, fit: 'clip' }),
    ];
    expect(fixedTableCapacitiesOf(columns, style, measure)).toEqual([
      { fullPerLine: 9, halfPerLine: 19, lines: 8 },
      { fullPerLine: 9, halfPerLine: 19, lines: 1 },
      { fullPerLine: 9, halfPerLine: 19, lines: 1 },
    ]);
  });

  it('1行も入らない低いセルでも、wrapShrink の列は1行と数える', () => {
    const columns = [column({ widthMm: 30, cellHeightMm: 1, fit: 'wrapShrink' })];
    expect(fixedTableCapacitiesOf(columns, style, measure)[0]?.lines).toBe(1);
  });
});
