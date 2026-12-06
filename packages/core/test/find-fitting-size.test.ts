import { describe, expect, it } from 'vitest';
import { findFittingSize } from '../src/index.js';

describe('findFittingSize', () => {
  const fitsUpTo = (limitPt: number) => (sizePt: number) => sizePt <= limitPt;

  it('最初の大きさで収まれば、そのまま返す', () => {
    expect(findFittingSize({ maxPt: 10, minPt: 5, stepPt: 0.25, fits: fitsUpTo(12) })).toEqual({
      sizePt: 10,
      fits: true,
    });
  });

  it('収まる最大の大きさを刻みに合わせて返す', () => {
    expect(findFittingSize({ maxPt: 10, minPt: 5, stepPt: 0.25, fits: fitsUpTo(7.6) })).toEqual({
      sizePt: 7.5,
      fits: true,
    });
  });

  it('下限が最初の大きさより大きくても、最初の大きさより大きくしない', () => {
    expect(findFittingSize({ maxPt: 6, minPt: 20, stepPt: 0.25, fits: fitsUpTo(4) })).toEqual({
      sizePt: 6,
      fits: false,
    });
    expect(findFittingSize({ maxPt: 4.5, minPt: 5, stepPt: 0.25, fits: fitsUpTo(3) })).toEqual({
      sizePt: 4.5,
      fits: false,
    });
    expect(findFittingSize({ maxPt: 6, minPt: 20, stepPt: 0.25, fits: fitsUpTo(30) })).toEqual({
      sizePt: 6,
      fits: true,
    });
  });

  it('下限でも収まらなければ fits: false を返す', () => {
    expect(findFittingSize({ maxPt: 10, minPt: 5, stepPt: 0.25, fits: fitsUpTo(4) })).toEqual({
      sizePt: 5,
      fits: false,
    });
  });
});
