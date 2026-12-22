import { describe, expect, it } from 'vitest';
import { findBarcodeProblem, renderBarcode, type BarcodeSymbology } from '../src/index.js';

describe('renderBarcode', () => {
  it('1次元バーコードは枠いっぱいに引き伸ばせる SVG にする', () => {
    const result = renderBarcode({ symbology: 'code128', value: 'TAG-261204-017' });
    expect(result.ok).toBe(true);
    if (!result.ok) return;
    expect(result.svg).toContain('preserveAspectRatio="none"');
    expect(result.dataUrl.startsWith('data:image/svg+xml;charset=utf-8,')).toBe(true);
  });

  it('2次元バーコードは縦横の比を保つ', () => {
    const result = renderBarcode({
      symbology: 'qrcode',
      value: 'TAG-261204-017',
      errorCorrection: 'H',
    });
    expect(result.ok && result.svg.includes('preserveAspectRatio="none"')).toBe(false);
  });

  it.each([
    ['qrcode', 'TAG-261204-017'],
    ['qrcode', '[)>\u001e06\u001dP89441-52130\u001dQ200\u001e\u0004'],
    ['datamatrix', 'TAG-261204-017'],
  ] as const)('2次元バーコード（%s）は正方形の SVG にする', (symbology, value) => {
    const result = renderBarcode({ symbology, value });
    if (!result.ok) throw new Error(result.message);
    const [, , width, height] = /viewBox="([\d.]+) ([\d.]+) ([\d.]+) ([\d.]+)"/
      .exec(result.svg)!
      .slice(1)
      .map(Number);
    expect(width).toBe(height);
  });

  it('SVG に文字の要素やスクリプトを含めない', () => {
    const result = renderBarcode({ symbology: 'code128', value: '<script>alert(1)</script>' });
    expect(result.ok).toBe(true);
    if (!result.ok) return;
    expect(result.svg).not.toContain('<script');
    expect(result.svg).not.toContain('<text');
  });

  it('その種類にできない値は理由を返す', () => {
    const result = renderBarcode({ symbology: 'ean13', value: '12345' });
    expect(result.ok).toBe(false);
    if (result.ok) return;
    expect(result.message).toContain('バーコードにできない値です');
  });

  it('空の値はバーコードにしない', () => {
    expect(renderBarcode({ symbology: 'qrcode', value: '' }).ok).toBe(false);
  });

  it('codabar（NW-7）はスタート・ストップ文字付きの値を描き、ないものはエラーにする', () => {
    expect(renderBarcode({ symbology: 'codabar', value: 'A123456789012A' }).ok).toBe(true);
    const result = renderBarcode({ symbology: 'codabar', value: '123456' });
    expect(result.ok).toBe(false);
  });

  it('ITF-14 のベアラーバー（枠）も、バーと同じ色で描く（Java と同じ）', () => {
    const result = renderBarcode({ symbology: 'itf14', value: '1490123456789', color: '#C62828' });
    if (!result.ok) throw new Error(result.message);
    expect(result.svg).not.toContain('#000000');
    expect(result.svg).toContain('fill="#c62828"');
  });
});

describe('バーコードにできる値（Java と同じ決まり）', () => {
  function expectRejected(symbology: BarcodeSymbology, value: string, reason: string): void {
    const result = renderBarcode({ symbology, value });
    expect(result.ok).toBe(false);
    expect(result.ok ? '' : result.message).toContain(reason);
    expect(findBarcodeProblem({ symbology, value })).toContain(reason);
  }

  it.each([
    ['ean13', '4901234567894 12'],
    ['ean13', '490123456789 12345'],
    ['upca', '012345678905 12'],
    ['upca', '01234567890 12345'],
    ['ean13', '４９０１２３４５６７８９４'],
  ] as const)(
    '%s はアドオン（空白の後の数字）や数字以外を受け付けない（%s）',
    (symbology, value) => {
      expectRejected(symbology, value, '数字');
    },
  );

  it.each([
    ['ean13', '490123456789'],
    ['ean13', '4901234567894'],
    ['upca', '01234567890'],
    ['upca', '012345678905'],
    ['ean8', '4901234'],
    ['ean8', '49012347'],
  ] as const)('%s は決まった桁数の数字を描く（%s）', (symbology, value) => {
    expect(renderBarcode({ symbology, value }).ok).toBe(true);
    expect(findBarcodeProblem({ symbology, value })).toBeUndefined();
  });

  it.each(['gs1-128', 'gs1-datamatrix'] as const)(
    '%s の値は ( で始める（bwip-js は A や ) の1文字を、データを捨てて描いてしまう）',
    (symbology) => {
      for (const value of ['A', ')', '9']) {
        expectRejected(symbology, value, '(01)04912345678904');
      }
    },
  );

  it.each([
    'qrcode',
    'datamatrix',
    'gs1-datamatrix',
    'pdf417',
    'code128',
    'gs1-128',
    'ean13',
    'code39',
    'itf14',
    'codabar',
    'japanpost',
  ] as const)('対になっていないサロゲートを含む値は、例外ではなく理由を返す（%s）', (symbology) => {
    for (const value of ['\ud800', 'A\udc00B', '(01)04912345678904(10)\ud83d']) {
      const result = renderBarcode({ symbology, value });
      expect(result.ok).toBe(false);
      expect(result.ok ? '' : result.message).toContain('サロゲート');
    }
  });

  it('対になっていないサロゲートは、印字データの検証でも知らせる（描くときに確かめる種類を除く）', () => {
    expect(findBarcodeProblem({ symbology: 'code39', value: 'AB\ud800' })).toContain('サロゲート');
    expect(findBarcodeProblem({ symbology: 'qrcode', value: 'AB\ud800' })).toBeUndefined();
  });
});

describe('1次元バーコードの長さの上限', () => {
  it.each([
    ['code128', 'A'.repeat(500)],
    ['code39', 'A'.repeat(500)],
    ['codabar', `A${'1'.repeat(498)}A`],
  ] as const)('%s は 500 文字まで描ける', (symbology, value) => {
    expect(renderBarcode({ symbology, value }).ok).toBe(true);
    expect(renderBarcode({ symbology, value: `${value}A` }).ok).toBe(false);
  });
});
