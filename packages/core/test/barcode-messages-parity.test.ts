import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { findBarcodeProblem, type BarcodeSymbology } from '../src/barcode/render-barcode.js';

/**
 * バーコードにできない値の理由が、Java（Barcodes.encode）と同じ文言になる（test/parity/barcode-messages.json）。
 * 以前は、Code 39 と NW-7 の誤りに bwip-js の英語の例外文をそのまま出していた（開発標準 7章：message は日本語）。
 * Java のテスト（BarcodeMessagesParityTest）は、同じファイルを Java の例外の文と比べる。
 */
interface BarcodeMessagesParity {
  readonly cases: readonly { symbology: BarcodeSymbology; value: string; message: string }[];
}

const parity = JSON.parse(
  readFileSync(new URL('../../../test/parity/barcode-messages.json', import.meta.url), 'utf8'),
) as BarcodeMessagesParity;

describe('バーコードにできない値の理由（Java と同じ入力）', () => {
  it.each(parity.cases)('$symbology $value', ({ symbology, value, message }) => {
    expect(findBarcodeProblem({ symbology, value })).toBe(
      `バーコードにできない値です（${message}）`,
    );
  });
});
