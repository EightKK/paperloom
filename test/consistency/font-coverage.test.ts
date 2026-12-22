import { access, readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { FONTS } from '@paperloom/core';
import { FONT_COVERAGE } from '../../packages/core/src/validation/font-coverage-data.js';
import {
  buildFontCoverage,
  decodeCodePoints,
  encodeCodePoints,
  FONT_SOURCES,
  JAVA_OUTPUT,
} from '../../scripts/lib/font-coverage.mjs';

/**
 * 書体ごとの描ける文字の表（印字データの検証 data.unsupported_character が使う）が、core と Java で同じで、
 * 今の書体から作り直したものと同じであることを確かめる。直すときは npm run font-coverage を実行する。
 */
const fontsDirectory =
  process.env.PAPERLOOM_FONTS ?? fileURLToPath(new URL('../../fonts', import.meta.url));
const hasFonts = await access(join(fontsDirectory, 'BIZUDGothic-Regular.ttf')).then(
  () => true,
  () => false,
);

describe('書体ごとの描ける文字の表', () => {
  it('Java の写し（font-coverage.json）が core の表・書体の名前と同じ', async () => {
    const families = Object.fromEntries(
      Object.entries(FONTS).map(([key, { family }]) => [key, family]),
    );
    expect(JSON.parse(await readFile(JAVA_OUTPUT, 'utf8'))).toEqual({ ...FONT_COVERAGE, families });
  });

  it('core のすべての書体を持つ', () => {
    expect(Object.keys(FONT_SOURCES).sort()).toEqual(Object.keys(FONTS).sort());
    expect(Object.keys(FONT_COVERAGE.fonts).sort()).toEqual(Object.keys(FONTS).sort());
  });

  it('範囲の書き方を元に戻せる', () => {
    const codePoints = [0x20, 0x21, 0x22, 0x3042, 0x4e00, 0x4e01, 0x20bb7];
    expect(decodeCodePoints(encodeCodePoints(new Set(codePoints)))).toEqual(codePoints);
  });

  // TTF は git に含めない（fonts/ に取得する）ので、ないときは作り直しの確認だけを飛ばす。
  it.skipIf(!hasFonts)('今の TTF と @fontsource から作り直したものと同じ', async () => {
    expect(await buildFontCoverage(fontsDirectory)).toEqual(FONT_COVERAGE);
  });
});
