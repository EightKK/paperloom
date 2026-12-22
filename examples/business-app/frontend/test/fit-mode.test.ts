import { describe, expect, it } from 'vitest';
import { fitZoom, previewZoomOf, PX_PER_MM, resizedFrame } from '../src/components/fit-mode.js';

/**
 * 帳票を枠に合わせる拡大率。拡大率を変えるとスクロールバーが出入りして枠の大きさが変わり、それでまた拡大率が
 * 変わる、という繰り返し（ResizeObserver loop completed with undelivered notifications）にならないことを確かめる。
 */

const A4 = { widthMm: 210, heightMm: 297 };

describe('枠の大きさの変化', () => {
  it('1px 未満の変化は無視する', () => {
    const previous = { width: 800, height: 600 };
    expect(resizedFrame(previous, { width: 800.4, height: 599.6 })).toBe(previous);
  });

  it('1px 以上変わったら、新しい大きさを使う', () => {
    const previous = { width: 800, height: 600 };
    const measured = { width: 785, height: 600 };
    expect(resizedFrame(previous, measured)).toBe(measured);
    expect(resizedFrame(previous, { width: 800, height: 612 })).toEqual({
      width: 800,
      height: 612,
    });
  });
});

describe('拡大率', () => {
  it('幅に合わせるとき、用紙の幅が枠の幅を超えない', () => {
    for (const width of [640, 777.7, 1000, 1234.5]) {
      const zoom = fitZoom({ width, height: 500 }, A4, 'width');
      expect(A4.widthMm * PX_PER_MM * zoom).toBeLessThanOrEqual(width);
      expect(A4.widthMm * PX_PER_MM * zoom).toBeGreaterThan(width - 1);
    }
  });

  it('1ページ全体を見せるとき、用紙が枠の幅と高さの両方に収まる', () => {
    const frame = { width: 1600, height: 900.3 };
    const zoom = fitZoom(frame, A4, 'page');
    expect(A4.heightMm * PX_PER_MM * zoom).toBeLessThanOrEqual(frame.height);
    expect(A4.widthMm * PX_PER_MM * zoom).toBeLessThanOrEqual(frame.width);
  });

  it('枠の大きさが分からないうちは原寸', () => {
    expect(fitZoom({ width: 0, height: 0 }, A4, 'width')).toBe(1);
  });
});

describe('画面での拡大率', () => {
  it('幅 120mm より狭い用紙は2倍、それ以外と読み込み中は等倍', () => {
    expect(previewZoomOf(100)).toBe(2);
    expect(previewZoomOf(120)).toBe(1);
    expect(previewZoomOf(210)).toBe(1);
    expect(previewZoomOf(undefined)).toBe(1);
  });
});
