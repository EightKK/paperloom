import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { renderBarcode } from '../src/index.js';

/**
 * GS1 の AI で書いた値を受け付けるかどうかを、Java のライブラリ（packages/pdfbox）と同じ表で確かめる。
 * 表（test/parity/gs1.json）は Java の Gs1ParityTest も読む。ここでは表が core（bwip-js の BWIPP の判定と、
 * bwip-js が受け付けてしまう値を断る core の決まり）の判定どおりであることを確かめ、Java のテストでは Java が
 * その表と同じ判定をすることを確かめる。
 */
type Gs1Symbology = 'gs1-128' | 'gs1-datamatrix';

interface Gs1Case {
  readonly value: string;
  /** 両方の種類での結果。種類で結果が違うときは種類ごと。 */
  readonly valid: boolean | Readonly<Record<Gs1Symbology, boolean>>;
}

const parity = JSON.parse(
  readFileSync(new URL('../../../test/parity/gs1.json', import.meta.url), 'utf8'),
) as { readonly cases: readonly Gs1Case[] };

const SYMBOLOGIES: readonly Gs1Symbology[] = ['gs1-128', 'gs1-datamatrix'];

describe.each(SYMBOLOGIES)('GS1 の値の検査（%s、Java と同じ結果）', (symbology) => {
  it.each(parity.cases)('$value', ({ value, valid }) => {
    const expected = typeof valid === 'boolean' ? valid : valid[symbology];
    const result = renderBarcode({ symbology, value });
    expect(result.ok, result.ok ? '受け付けた' : result.message).toBe(expected);
  });
});
