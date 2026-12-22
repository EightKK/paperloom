import { describe, expect, it } from 'vitest';
import { parsePgm } from '../../scripts/lib/page-diff.mjs';

/**
 * compare-renderers がページの見た目を比べるときに読む、pdftoppm の画像（PGM）。
 * 以前は、頭書きが途中で切れていると読み終わらず（いつまでも止まらない）、画素が足りないと、足りない分を
 * もう一方の PDF と同じ画素として数えていた（違いを少なく見積もり、一致と見誤る）。
 */
function pgm(text: string): Buffer {
  return Buffer.from(text, 'latin1');
}

describe('parsePgm', () => {
  it('幅・高さと、1バイトずつの画素を読む', () => {
    const image = parsePgm(pgm('P5\n2 1\n255\n\x10\x20'));
    expect(image.width).toBe(2);
    expect(image.height).toBe(1);
    expect([...image.pixels]).toEqual([0x10, 0x20]);
  });

  it('頭書きの注釈（# から行末まで）を読み飛ばす', () => {
    const image = parsePgm(pgm('P5\n# pdftoppm\n2 1\n# 濃さ\n255\n\x10\x20'));
    expect([...image.pixels]).toEqual([0x10, 0x20]);
  });

  it.each([
    ['頭書きが途中で切れている', 'P5\n2 1\n255'],
    ['注釈が閉じていない', 'P5\n# pdftoppm'],
    ['P5 でない', 'P2\n2 1\n255\n16 32'],
  ])('%s画像は、読み終えずに例外にする', (_, text) => {
    expect(() => parsePgm(pgm(text))).toThrow('頭書き');
  });

  it('画素が足りない画像は、例外にする', () => {
    expect(() => parsePgm(pgm('P5\n2 2\n255\n\x10\x20\x30'))).toThrow('2×2 のうち 3');
  });

  it('1画素が2バイトの画像は、例外にする', () => {
    expect(() => parsePgm(pgm('P5\n1 1\n65535\n\x00\x10'))).toThrow('65535');
  });
});
