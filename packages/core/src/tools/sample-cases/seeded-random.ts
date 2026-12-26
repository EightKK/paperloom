/** 0 以上 1 未満の数を返す関数。 */
export type Random = () => number;

const UINT32_RANGE = 2 ** 32;

/**
 * seed から決まる乱数（mulberry32）。Math.random は seed を渡せず、見つけた問題を再現できないので使わない。
 *
 * @example const random = seededRandom(1); random(); // 何度実行しても同じ並び
 */
export function seededRandom(seed: number): Random {
  let state = seed >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let mixed = Math.imul(state ^ (state >>> 15), state | 1);
    mixed ^= mixed + Math.imul(mixed ^ (mixed >>> 7), mixed | 61);
    return ((mixed ^ (mixed >>> 14)) >>> 0) / UINT32_RANGE;
  };
}
