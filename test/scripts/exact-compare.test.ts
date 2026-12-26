import { inflateSync } from 'node:zlib';
import { describe, expect, it } from 'vitest';
import {
  cropImage,
  encodePng,
  findColorDifferences,
  markDifferences,
  type ColorImage,
} from '../../packages/cli/src/lib/color-image.mjs';
import { toAreaMm } from '../../packages/cli/src/lib/diff-areas.mjs';
import { compareStructure } from '../../scripts/lib/exact-compare.mjs';

/**
 * compare-definitions が、変更前後の画像を許容値なしで比べる計算。
 * 今の compare-renderers の比べ方が見逃す違い（test/scripts/image-diff.test.ts）を、見つけられることを確かめる。
 */
const PAGE = { width: 414, height: 585 };
/** 上の大きさが A4（210mm）になる解像度。 */
const DPI = 50;

type Rgb = readonly [red: number, green: number, blue: number];
type Square = { x: number; y: number; size: number; color: Rgb };

const BLACK: Rgb = [0, 0, 0];

/** 白紙に、色の付いた四角を置いた画像。 */
function pageWith(...squares: Square[]): ColorImage {
  const { width, height } = PAGE;
  const pixels = new Uint8Array(width * height * 3).fill(255);
  for (const { x, y, size, color } of squares) {
    for (let index = 0; index < size * size; index += 1) {
      const position = ((y + Math.floor(index / size)) * width + x + (index % size)) * 3;
      pixels.set(color, position);
    }
  }
  return { width, height, pixels };
}

const SQUARE: Square = { x: 100, y: 100, size: 40, color: BLACK };

describe('findColorDifferences', () => {
  it('同じ画像には違いがない', () => {
    expect(findColorDifferences(pageWith(SQUARE), pageWith(SQUARE), DPI)).toEqual([]);
  });

  it('40 画素四方の黒い四角がなくなったら、その場所を返す', () => {
    const [area, ...rest] = findColorDifferences(pageWith(SQUARE), pageWith(), DPI);
    expect(rest).toEqual([]);
    expect(area).toEqual({ x: 100, y: 100, width: 40, height: 40, pixels: 1600 });
    expect(toAreaMm(area!, DPI)).toEqual({ xMm: 50.8, yMm: 50.8, widthMm: 20.3, heightMm: 20.3 });
  });

  it('明るさの同じ色（赤と緑）への変更を見つける', () => {
    const red = pageWith({ ...SQUARE, color: [255, 0, 0] });
    const green = pageWith({ ...SQUARE, color: [0, 130, 0] });
    expect(findColorDifferences(red, green, DPI)).toHaveLength(1);
  });

  it('1画素の、1段階だけの色の違いも見つける', () => {
    const dot: Square = { x: 413, y: 584, size: 1, color: [255, 255, 254] };
    expect(findColorDifferences(pageWith(), pageWith(dot), DPI)).toEqual([
      { x: 413, y: 584, width: 1, height: 1, pixels: 1 },
    ]);
  });

  it('離れた違いは分け、上から左からの順に返す', () => {
    const after = pageWith(
      { x: 10, y: 300, size: 5, color: BLACK },
      { x: 200, y: 20, size: 5, color: BLACK },
      { x: 20, y: 20, size: 5, color: BLACK },
    );
    const areas = findColorDifferences(pageWith(), after, DPI);
    expect(areas.map(({ x, y }) => [x, y])).toEqual([
      [20, 20],
      [200, 20],
      [10, 300],
    ]);
  });

  it('ラベルで 2.5mm 離れた項目の違いを、1つにまとめない', () => {
    const gap = Math.round((2.5 * 150) / 25.4);
    const after = pageWith(
      { x: 100, y: 100, size: 20, color: BLACK },
      { x: 100, y: 120 + gap, size: 20, color: BLACK },
    );
    expect(findColorDifferences(pageWith(), after, 150)).toHaveLength(2);
  });

  it('大きさの違う画像は比べない', () => {
    const small: ColorImage = { width: 1, height: 1, pixels: new Uint8Array(3) };
    expect(() => findColorDifferences(pageWith(), small, DPI)).toThrow('大きさ');
  });
});

describe('compareStructure', () => {
  const a4 = { widthMm: 210, heightMm: 297 };
  it.each([
    ['同じ用紙', a4, a4, undefined],
    ['用紙の大きさの違い', a4, { widthMm: 210, heightMm: 297.1 }, 'pageSize'],
    ['最後のページの欠落', a4, undefined, 'pageRemoved'],
    ['ページの増加', undefined, a4, 'pageAdded'],
  ])('%s', (_, before, after, kind) => {
    expect(compareStructure(2, before, after)?.kind).toBe(kind);
  });
});

describe('違うところを見せる画像', () => {
  it('違う画素を赤、ほかを薄くする', () => {
    const marked = markDifferences(pageWith(SQUARE), pageWith());
    const at = (x: number, y: number) => [
      ...marked.pixels.slice((y * PAGE.width + x) * 3, (y * PAGE.width + x) * 3 + 3),
    ];
    expect(at(100, 100)).toEqual([220, 0, 0]);
    expect(at(0, 0)).toEqual([255, 255, 255]);
  });

  it('切り抜きは、画像の外に出る余白を切り詰める', () => {
    const cropped = cropImage(pageWith(SQUARE), { x: 2, y: 100, width: 100, height: 3 }, 5);
    expect([cropped.width, cropped.height]).toEqual([107, 13]);
    // 切り抜きの中の (100, 5) は、元の画像の (100, 100)。
    const start = (5 * 107 + 100) * 3;
    expect([...cropped.pixels.slice(start - 3, start + 3)]).toEqual([255, 255, 255, 0, 0, 0]);
  });

  it('PNG の大きさと画素を、そのまま書く', () => {
    const png = encodePng({ width: 2, height: 1, pixels: new Uint8Array([1, 2, 3, 4, 5, 6]) });
    expect([png.readUInt32BE(16), png.readUInt32BE(20)]).toEqual([2, 1]);
    const start = png.indexOf('IDAT') + 4;
    const length = png.readUInt32BE(start - 8);
    const raw = inflateSync(png.subarray(start, start + length));
    expect([...raw]).toEqual([0, 1, 2, 3, 4, 5, 6]);
  });
});
