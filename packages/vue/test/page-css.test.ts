import { describe, expect, it } from 'vitest';
import { buildPageCss } from '../src/index.js';

describe('buildPageCss', () => {
  it('用紙の大きさと余白を指定する', () => {
    expect(
      buildPageCss({
        paper: { widthMm: 70, heightMm: 40, marginMm: 0 },
        pagination: { mode: 'single' },
      }),
    ).toBe('@page { size: 70mm 40mm; margin: 0mm; }');
  });

  it('flow の帳票では余白にページ番号を描く', () => {
    const css = buildPageCss(
      {
        paper: { widthMm: 210, heightMm: 297, marginMm: 12 },
        pagination: { mode: 'flow', pageNumber: { position: 'bottom-right', fontPt: 8 } },
      },
      { fontFamily: 'Test' },
    );
    expect(css).toBe(
      '@page { size: 210mm 297mm; margin: 12mm; @bottom-right { content: counter(page) " / " counter(pages); font-family: Test; font-size: 8pt; color: #000000; } }',
    );
  });
});
