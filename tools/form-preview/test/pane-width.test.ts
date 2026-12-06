import { describe, expect, it } from 'vitest';
import {
  clampPaneWidth,
  draggedPaneWidth,
  MAX_PANE_WIDTH_PX,
  MIN_PANE_WIDTH_PX,
  parseSavedWidth,
} from '../src/pane-width.js';

describe('clampPaneWidth', () => {
  it('下限と上限の間に収める', () => {
    expect(clampPaneWidth(100, 3000)).toBe(MIN_PANE_WIDTH_PX);
    expect(clampPaneWidth(300.4, 3000)).toBe(300);
    expect(clampPaneWidth(5000, 3000)).toBe(MAX_PANE_WIDTH_PX);
  });

  it('画面の幅の4割を超えない（中央に帳票を置く場所を残す）', () => {
    expect(clampPaneWidth(700, 1000)).toBe(400);
  });

  it('画面がとても狭くても、下限より狭くしない', () => {
    expect(clampPaneWidth(300, 300)).toBe(MIN_PANE_WIDTH_PX);
  });

  it('数でない値は下限にする', () => {
    expect(clampPaneWidth(Number.NaN, 2000)).toBe(MIN_PANE_WIDTH_PX);
  });
});

describe('draggedPaneWidth', () => {
  it('左の欄は境目を右へ動かすと広がる', () => {
    expect(draggedPaneWidth(280, 100, 160, 'left', 2000)).toBe(340);
  });

  it('右の欄は境目を左へ動かすと広がる', () => {
    expect(draggedPaneWidth(380, 1000, 940, 'right', 2000)).toBe(440);
    expect(draggedPaneWidth(380, 1000, 1100, 'right', 2000)).toBe(280);
  });
});

describe('parseSavedWidth', () => {
  it('保存した幅を読み、読めなければ既定の幅にする', () => {
    expect(parseSavedWidth('320', 280, 2000)).toBe(320);
    expect(parseSavedWidth(null, 280, 2000)).toBe(280);
    expect(parseSavedWidth('abc', 280, 2000)).toBe(280);
    expect(parseSavedWidth('0', 280, 2000)).toBe(280);
  });
});
