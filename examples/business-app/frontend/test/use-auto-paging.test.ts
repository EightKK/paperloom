import { describe, expect, it } from 'vitest';
import { evenStarts, pageAt, pageStops } from '../src/shopfloor/use-auto-paging.js';

/**
 * モニタのページ送りで止まる位置。用紙と用紙のあいだには画面だけの余白（paperloom.css の .pl-sheet の
 * margin）があるので、用紙の高さずつ送ると1回ごとに余白の分だけずれていく。描いた用紙の位置で止まることを確かめる。
 */

const SHEET_PX = 900;
const GAP_PX = 22.75; // 6mm（約 22.7px）。テストの計算に端数の誤差が出ないよう、2進数で割り切れる値にする
const PADDING_PX = 24; // 枠の上下の余白（SheetViewer の gutter）

/** 用紙を count 枚、余白をはさんで縦に並べたときの、各用紙の上端（1枚目の上端から）。 */
function sheetTops(count: number): number[] {
  return Array.from({ length: count }, (_, index) => index * (SHEET_PX + GAP_PX));
}

/** 1ページ全体を枠に収めたとき、最後まで送れる距離（scrollHeight - clientHeight）。 */
function maxScrollOf(count: number): number {
  const scrollHeight = PADDING_PX + count * SHEET_PX + (count - 1) * GAP_PX;
  return scrollHeight - (SHEET_PX + PADDING_PX);
}

describe('1ページ全体を見せるときのページ送り', () => {
  it('12枚の作業指示書は12ページで、どのページも用紙の上端で止まる', () => {
    const stops = pageStops(sheetTops(12), maxScrollOf(12));
    expect(stops).toHaveLength(12);
    expect(stops).toEqual(sheetTops(12));
  });

  it('1枚だけなら1ページ', () => {
    expect(pageStops(sheetTops(1), maxScrollOf(1))).toEqual([0]);
  });

  it('止まる位置を少し過ぎていても、そのページとみなす', () => {
    const stops = pageStops(sheetTops(12), maxScrollOf(12));
    expect(pageAt(stops, 0)).toBe(1);
    expect(pageAt(stops, (stops[10] ?? 0) + 1)).toBe(11);
    expect(pageAt(stops, (stops[11] ?? 0) - 1)).toBe(12);
    expect(pageAt(stops, maxScrollOf(12))).toBe(12);
  });
});

describe('止まる位置の一覧', () => {
  it('最後まで送れる距離を超える位置は、最後の位置にまとめる', () => {
    expect(pageStops([0, 500, 1000, 1500], 1200)).toEqual([0, 500, 1000, 1200]);
    expect(pageStops([0, 500, 1000, 1500], 1000)).toEqual([0, 500, 1000]);
  });

  it('帳票の終わりが最後のページで見えるようにする', () => {
    expect(pageStops([0, 500], 1300)).toEqual([0, 500, 1300]);
  });

  it('送れなければ1ページ', () => {
    expect(pageStops([0, 500], 0)).toEqual([0]);
  });
});

describe('幅に合わせるときのページ送り', () => {
  it('画面の高さの一定の割合ずつ送り、最後は帳票の終わりで止まる', () => {
    const starts = evenStarts(800, 2000);
    expect(starts).toEqual([800, 1600]);
    expect(pageStops(starts, 2000)).toEqual([0, 800, 1600, 2000]);
  });

  it('送る量が 0 でも止まる位置を作りすぎない', () => {
    expect(evenStarts(0, 10).length).toBeLessThanOrEqual(10);
  });
});
