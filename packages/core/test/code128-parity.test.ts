import { readFileSync } from 'node:fs';
import bwipjs from 'bwip-js';
import { describe, expect, it } from 'vitest';

/**
 * Code 128 と GS1-128 のバーの突き合わせ用のケース（test/parity/code128.json）が、bwip-js の出力と同じであることを
 * 確かめる。Java のテスト（Code128ParityTest）は、同じファイルのバーと Java の出力を比べる。
 */
interface Code128Parity {
  readonly cases: readonly { symbology: string; value: string; bars: string }[];
}

const parity = JSON.parse(
  readFileSync(new URL('../../../test/parity/code128.json', import.meta.url), 'utf8'),
) as Code128Parity;

describe('Code 128 のバー（Java と同じ入力）', () => {
  it.each(parity.cases)('$symbology $value', ({ symbology, value, bars }) => {
    const [first] = bwipjs.raw(symbology, value, '') as { sbs: number[] }[];
    const actual = (first?.sbs ?? [])
      .map((width, index) => (index % 2 === 0 ? '1' : '0').repeat(width))
      .join('');
    expect(actual).toBe(bars);
  });
});
