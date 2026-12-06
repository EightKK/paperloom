import { describe, expect, it } from 'vitest';
import type { FixedTableComponent, TextComponent } from '@paperloom/core';
import { layoutFixedTable } from '../src/layout/fixed-table-layout.js';
import { dashArrayOf, insetRect, lineSvgLayout } from '../src/layout/stroke.js';
import { placementStyle } from '../src/layout/placement-style.js';

const text: TextComponent = { type: 'text', text: 'A', xMm: 2, yMm: 3, widthMm: 40, heightMm: 5 };

describe('placementStyle', () => {
  it('box の中では座標と大きさを mm で指定する', () => {
    expect(placementStyle(text, 'box')).toEqual({
      position: 'absolute',
      left: '2mm',
      top: '3mm',
      width: '40mm',
      height: '5mm',
    });
  });

  it('row の中では widthMm を固定幅、weight を比率にする', () => {
    expect(placementStyle({ type: 'text', text: 'A', widthMm: 20 }, 'row')).toMatchObject({
      flex: '0 0 20mm',
    });
    expect(placementStyle({ type: 'text', text: 'A', weight: 2 }, 'row')).toMatchObject({
      flex: '2 1 0',
    });
  });
});

/** 小数の計算誤差を除くため、数値を小数6桁に丸める。 */
function rounded<T>(value: T): T {
  return JSON.parse(
    JSON.stringify(value, (_key, item: unknown) =>
      typeof item === 'number' ? Math.round(item * 1e6) / 1e6 : item,
    ),
  ) as T;
}

describe('stroke', () => {
  const line = { color: '#000000', style: 'solid', thicknessMm: 0.4 } as const;

  it('横線の SVG は、線の太さの半分だけ外側に広げる', () => {
    expect(
      rounded(lineSvgLayout({ ...line, fromXMm: 0, fromYMm: 10, toXMm: 50, toYMm: 10 })),
    ).toEqual({
      box: { xMm: -0.2, yMm: 9.8, widthMm: 50.4, heightMm: 0.4 },
      x1: 0.2,
      y1: 0.2,
      x2: 50.2,
      y2: 0.2,
    });
  });

  it('右上から左下への線も、左上を起点にした座標にする', () => {
    const layout = rounded(
      lineSvgLayout({ ...line, fromXMm: 30, fromYMm: 0, toXMm: 10, toYMm: 20 }),
    );
    expect(layout.box).toEqual({ xMm: 9.8, yMm: -0.2, widthMm: 20.4, heightMm: 20.4 });
    expect([layout.x1, layout.y1, layout.x2, layout.y2]).toEqual([20.2, 0.2, 0.2, 20.2]);
  });

  it('破線と点線は、細い線でも見分けられる間隔にする', () => {
    expect(dashArrayOf('solid', 0.2)).toBeUndefined();
    expect(dashArrayOf('dashed', 0.2)).toBe('1 0.6');
    expect(dashArrayOf('dashed', 0.5)).toBe('2 1');
    expect(dashArrayOf('dotted', 0.2)).toBe('0 0.5');
  });

  it('四角形の枠線を内側に収める', () => {
    expect(rounded(insetRect(68, 38, 0.2))).toEqual({
      xMm: 0.1,
      yMm: 0.1,
      widthMm: 67.8,
      heightMm: 37.8,
    });
  });
});

describe('layoutFixedTable', () => {
  const table: FixedTableComponent = {
    type: 'fixedTable',
    source: 'lines',
    xMm: 0,
    yMm: 0,
    rowHeightMm: 8,
    headerHeightMm: 6,
    columns: [
      { header: '品名', field: 'name', widthMm: 100 },
      { header: '金額', field: 'amount', widthMm: 40 },
    ],
  };

  it('見出しと行の位置、全体の大きさを計算する', () => {
    const layout = layoutFixedTable(table, 3);
    expect(layout).toMatchObject({ widthMm: 140, heightMm: 30, rowTopsMm: [6, 14, 22] });
    expect(layout.columns).toEqual([
      { xMm: 0, widthMm: 100, hasLower: false },
      { xMm: 100, widthMm: 40, hasLower: false },
    ]);
  });

  it('罫線の引き方ごとに線の数が変わる', () => {
    const count = (borders: FixedTableComponent['borders']) =>
      layoutFixedTable({ ...table, borders }, 3).lines.length;
    expect(count('all')).toBe(5 + 3);
    expect(count('horizontal')).toBe(5);
    expect(count('outer')).toBe(5);
    expect(count('none')).toBe(0);
  });
});
