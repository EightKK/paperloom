import { describe, expect, it } from 'vitest';
import {
  countCharacters,
  estimateCapacity,
  formatCapacity,
  formatCapacityShort,
  formatCharacterCount,
  type TextBoxMetrics,
} from '../src/inspect/text-capacity.js';

const base: TextBoxMetrics = {
  widthPx: 120,
  heightPx: 50,
  fullWidthPx: 10,
  halfWidthPx: 5,
  lineHeightPx: 12,
  isSingleLine: false,
  isVertical: false,
};

describe('estimateCapacity', () => {
  it('幅と高さから、1行の文字数と行数を求める', () => {
    expect(estimateCapacity(base)).toEqual({ fullPerLine: 12, halfPerLine: 24, lines: 4 });
  });

  it('測った値の端数で、ちょうど入る文字数が減らない', () => {
    expect(estimateCapacity({ ...base, widthPx: 119.9 }).fullPerLine).toBe(12);
  });

  it('1行に収める枠（shrink・clip）は1行', () => {
    expect(estimateCapacity({ ...base, isSingleLine: true }).lines).toBe(1);
  });

  it('高さの決まっていない枠は、行数を決めない', () => {
    expect(estimateCapacity({ ...base, heightPx: undefined }).lines).toBeUndefined();
  });

  it('1行も入らない高さでも、1行と数える', () => {
    expect(estimateCapacity({ ...base, heightPx: 5 }).lines).toBe(1);
  });

  it('縦書きでは、行の長さが高さ、行の並びが幅になる', () => {
    const capacity = estimateCapacity({ ...base, widthPx: 25, heightPx: 100, isVertical: true });
    expect(capacity).toEqual({ fullPerLine: 10, halfPerLine: 20, lines: 2 });
  });

  it('幅が0や文字の幅が測れないときは0文字', () => {
    expect(estimateCapacity({ ...base, widthPx: 0 }).fullPerLine).toBe(0);
    expect(estimateCapacity({ ...base, fullWidthPx: 0 }).fullPerLine).toBe(0);
  });
});

describe('formatCapacity', () => {
  it('行数に合わせて文にする', () => {
    expect(formatCapacity({ fullPerLine: 12, halfPerLine: 24, lines: 2 })).toBe(
      '全角12字×2行（半角24字/行）',
    );
    expect(formatCapacity({ fullPerLine: 12, halfPerLine: 24, lines: 1 })).toBe(
      '全角12字（半角24字）',
    );
    expect(formatCapacity({ fullPerLine: 12, halfPerLine: 24, lines: undefined })).toBe(
      '全角12字/行（半角24字/行・行数は可変）',
    );
  });

  it('札には短く出す', () => {
    expect(formatCapacityShort({ fullPerLine: 8, halfPerLine: 16, lines: 3 })).toBe('全8×3行');
    expect(formatCapacityShort({ fullPerLine: 8, halfPerLine: 16, lines: 1 })).toBe('全8字');
  });
});

describe('countCharacters', () => {
  it('全角と半角（半角カナを含む）を分けて数え、改行は数えない', () => {
    expect(countCharacters('納品書 No.12\nｶﾅ')).toEqual({ full: 3, half: 8 });
  });

  it('サロゲートペアの文字は1文字と数える', () => {
    expect(countCharacters('𠮷野家')).toEqual({ full: 3, half: 0 });
  });

  it('文字数を文にする', () => {
    expect(formatCharacterCount({ full: 3, half: 0 })).toBe('3字（全角）');
    expect(formatCharacterCount({ full: 0, half: 4 })).toBe('4字（半角）');
    expect(formatCharacterCount({ full: 2, half: 3 })).toBe('5字（全角2・半角3）');
  });
});
