import { describe, expect, it } from 'vitest';
import { browserErrorsOf, isUndrawn, javaErrorsOf } from '../src/lib/issue-text.mjs';

/** 描けなかった部品のある帳票を合格にしないよう、描画の問題からエラーだけを取り出す。 */
describe('描けなかったところ', () => {
  it('画面の問題から、エラーだけを取り出す', () => {
    const issues = [
      { severity: 'error', code: 'render.asset_missing', path: '/body', message: '画像がない' },
      { severity: 'warning', code: 'render.text_overflow', path: '/body', message: 'はみ出し' },
    ];
    expect(browserErrorsOf(issues)).toEqual(['render.asset_missing /body 画像がない']);
  });

  it('部品を描けなかった問題と、部品は描けている問題を見分ける', () => {
    expect(isUndrawn('render.asset_missing /body 画像')).toBe(true);
    expect(isUndrawn('render.barcode_invalid /body 値')).toBe(true);
    expect(isUndrawn('render.missing_glyph /body 文字')).toBe(false);
  });

  it('Java の標準エラーから、エラーの行だけを取り出す', () => {
    const stderr = [
      'エラー render.asset_missing /body/children/0 画像「images/a.png」を読み込めません',
      '警告 render.text_overflow /body/children/1 はみ出し',
      '12月 26, 2026 org.apache.pdfbox の警告',
      '',
    ].join('\r\n');
    expect(javaErrorsOf(stderr)).toEqual([
      'render.asset_missing /body/children/0 画像「images/a.png」を読み込めません',
    ]);
    expect(javaErrorsOf('')).toEqual([]);
  });
});
