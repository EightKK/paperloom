import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { renderBarcode } from '../src/index.js';

/**
 * DataMatrix の図柄。test/parity/datamatrix.json の期待値（Java の出力）と、core が描く SVG の図柄が
 * 同じであることを確かめる。Java の DataMatrixParityTest も同じファイルを読む。
 */
interface DataMatrixParity {
  readonly cases: readonly { name: string; value: string; rows: string[] }[];
}

const parity = JSON.parse(
  readFileSync(new URL('../../../test/parity/datamatrix.json', import.meta.url), 'utf8'),
) as DataMatrixParity;

/** bwip-js の SVG の、1モジュールの大きさ。 */
const UNITS_PER_MODULE = 2;

/**
 * SVG の塗りの輪郭（fill-rule は evenodd）を、行ごとの "1"（黒）と "0"（白）にする。
 * モジュールの中心から左にある縦の辺の数が奇数なら、塗りの内側にある。
 */
function rowsOf(svg: string, size: number): string[] {
  const path = / d="([^"]*)"/.exec(svg)?.[1] ?? '';
  const outlines = path
    .split('Z')
    .map((outline) => [...outline.matchAll(/([\d.]+) ([\d.]+)/g)].map(([, x, y]) => [+x!, +y!]));
  const edges = outlines.flatMap((points) =>
    points.flatMap(([x, y], index) => {
      const [nextX, nextY] = points[(index + 1) % points.length]!;
      return x === nextX
        ? [{ x: x!, top: Math.min(y!, nextY!), bottom: Math.max(y!, nextY!) }]
        : [];
    }),
  );
  const isDark = (row: number, column: number): boolean => {
    const [x, y] = [(column + 0.5) * UNITS_PER_MODULE, (row + 0.5) * UNITS_PER_MODULE];
    return edges.filter((edge) => edge.x < x && edge.top < y && y < edge.bottom).length % 2 === 1;
  };
  const indexes = Array.from({ length: size }, (_, index) => index);
  return indexes.map((row) => indexes.map((column) => (isDark(row, column) ? '1' : '0')).join(''));
}

describe('DataMatrix の図柄（Java と同じ結果）', () => {
  it.each(parity.cases)('$name', ({ value, rows }) => {
    const result = renderBarcode({ symbology: 'datamatrix', value });
    if (!result.ok) throw new Error(result.message);
    expect(rowsOf(result.svg, result.widthModules)).toEqual(rows);
  });
});

describe('DataMatrix に入りきらない値', () => {
  const TOO_LONG = 'バーコードにできない値です（DataMatrix に入りきらない長さの値です）';

  it.each([
    ['数字', '1', 3116],
    ['英小文字', 'a', 2335],
    ['日本語', '検', 518],
  ])('%s は %s を %i 文字まで', (_, character, limit) => {
    const render = (length: number) =>
      renderBarcode({ symbology: 'datamatrix', value: character.repeat(length) });
    expect(render(limit).ok).toBe(true);
    expect(render(limit + 1)).toEqual({ ok: false, message: TOO_LONG });
  });
});
