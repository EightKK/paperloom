import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { formatValue } from '../src/index.js';

/**
 * 書式を付けない数値の文字。test/parity/number-text.json の期待値（JavaScript の String(number)）と、
 * formatValue が書式なしで作る文字が同じであることを確かめる。Java のテスト（NumberTextParityTest）は、
 * 同じファイルの期待値と ScalarValues.toJsString を比べる。
 */
interface NumberTextParity {
  readonly cases: readonly { number: number; text: string }[];
}

const parity = JSON.parse(
  readFileSync(new URL('../../../test/parity/number-text.json', import.meta.url), 'utf8'),
) as NumberTextParity;

describe('書式を付けない数値の文字（Java と同じ結果）', () => {
  it.each(parity.cases)('$text', ({ number, text }) => {
    expect(formatValue(number)).toBe(text);
  });
});
