import { readFile } from 'node:fs/promises';
import { describe, expect, it } from 'vitest';
// @ts-expect-error 型定義のないスクリプト（scripts/lib）を読み込む
import { buildGs1Syntax, GS1_SYNTAX_FILE, readBwipJs } from '../scripts/lib/gs1-syntax.mjs';

/**
 * Java のライブラリ（packages/pdfbox）が GS1 の値の検査に使う AI の規則の表（gs1-syntax.json）が、core の描画に使う
 * bwip-js の barcode.ps と同じであることを確かめる。違うと、ブラウザと Java で受け付ける値が変わる。
 * 直すときは npm run gs1-syntax を実行する（bwip-js を上げたときなど）。
 */
describe('GS1 の AI の規則の表', () => {
  it('bwip-js の barcode.ps から作り直したものと同じ', async () => {
    const { barcodePs, version } = await readBwipJs();
    const committed: unknown = JSON.parse(await readFile(GS1_SYNTAX_FILE, 'utf8'));
    expect(committed).toEqual(buildGs1Syntax(barcodePs, version));
  });

  it('BWIPP の表の書き方どおりに読む', async () => {
    const { barcodePs, version } = await readBwipJs();
    const syntax = buildGs1Syntax(barcodePs, version);
    // 1つの辞書を複数の AI で共有する書き方（(3100) exch dup (3101) exch dup …）を、AI ごとに読めていること。
    expect(syntax.ais['3105']).toEqual({
      parts: [{ cset: 'N', min: 6, max: 6, opt: false, linters: [] }],
      ex: ['310n'],
      req: [[['01'], ['02']]],
    });
    // 省略できる部分（opt）と、組で必要な AI（[ (01) (21) ]）。
    expect(syntax.ais['253'].parts[1]).toEqual({
      cset: 'X',
      min: 1,
      max: 17,
      opt: true,
      linters: [],
    });
    expect(syntax.ais['8030'].req[0]).toContainEqual(['01', '21']);
    // 文字列の中のエスケープ（\( と \)）を戻した文字の集合。
    expect(syntax.characterSets.cset82).toBe(
      '!"%&\'()*+,-./0123456789:;<=>?ABCDEFGHIJKLMNOPQRSTUVWXYZ_abcdefghijklmnopqrstuvwxyz',
    );
    expect(syntax.codeLists.iso3166).toContain('392');
    expect(syntax.fixedLengthPrefixes).toContain('41');
  });

  it('知らない命令があれば、違う表を作らずに例外にする', () => {
    const broken = [
      '% Barcode Writer in Pure PostScript - Version 2026-01-01',
      '%%BeginResource: uk.co.terryburton.bwipp gs1process 0.0',
      '/gs1syntax << << /parts [] >> (01) exch dup pop >> readonly def',
      '/unknown 1 2 mul def',
      '/init {',
    ].join('\n');
    expect(() => buildGs1Syntax(broken, '0.0.0')).toThrow('mul');
  });
});
