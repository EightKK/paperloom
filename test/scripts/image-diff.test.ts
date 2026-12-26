import { describe, expect, it } from 'vitest';
import { blur, differencePercent, type GrayImage } from '../../scripts/lib/image-diff.mjs';

/**
 * compare-renderers の画素の比べ方の、今の挙動を固定する。
 * 見つけられない違い（小さい領域の欠落・明るさの同じ色の変更）も、そのまま期待値にしている。
 * 比べ方を変えるときに、どの違いを新しく見つけられるようになったかを示すためで、見逃してよいという意味ではない。
 */
const PAGE = { width: 414, height: 585 };
const WHITE = 255;
/** compare-renderers の --threshold の既定値（%）。 */
const DEFAULT_THRESHOLD = 1;

type Rgb = readonly [red: number, green: number, blue: number];

/** 1色で塗った画像。 */
function plain(level: number, { width, height } = PAGE): GrayImage {
  return { width, height, pixels: new Uint8Array(width * height).fill(level) };
}

/** 白紙の、左上から 100 画素ずつ離れた位置に 40×40 画素の四角を置いた画像。 */
function withSquare(level: number): GrayImage {
  const image = plain(WHITE);
  for (let y = 100; y < 140; y += 1) {
    const start = y * image.width + 100;
    image.pixels.fill(level, start, start + 40);
  }
  return image;
}

/** 色の明るさ。compare-renderers は pdftoppm -gray で灰色にしてから比べるので、比べる前に色の違いが失われる。 */
function luminance([red, green, blue]: Rgb): number {
  return Math.round(0.3 * red + 0.59 * green + 0.11 * blue);
}

/** compare-renderers と同じく、ぼかしてから数える。 */
function compare(a: GrayImage, b: GrayImage): number {
  return differencePercent(blur(a), blur(b));
}

describe('画素の比べ方（今の挙動）', () => {
  it('同じ画像の違いは 0', () => {
    expect(compare(withSquare(0), withSquare(0))).toBe(0);
  });

  it('用紙の大きさが違えば 100', () => {
    expect(compare(plain(WHITE), plain(WHITE, { width: 414, height: 586 }))).toBe(100);
  });

  it('全面の違いは 100', () => {
    expect(compare(plain(WHITE), plain(0))).toBe(100);
  });

  it('40 画素四方の黒い四角がなくなっても、既定の上限を超えない', () => {
    const percent = compare(withSquare(0), plain(WHITE));
    expect(percent).toBeCloseTo(0.7234, 4);
    expect(percent).toBeLessThanOrEqual(DEFAULT_THRESHOLD);
  });

  it('明るさの同じ色（赤と緑）への変更は、違いとして数えない', () => {
    const red: Rgb = [255, 0, 0];
    const green: Rgb = [0, 130, 0];
    expect(luminance(red)).toBe(luminance(green));
    expect(compare(withSquare(luminance(red)), withSquare(luminance(green)))).toBe(0);
  });
});
