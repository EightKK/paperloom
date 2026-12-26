import type { FormDefinition } from '../definition/form-definition.js';
import { walkComponents } from '../definition/walk-components.js';
import { withComponentIds } from '../validation/component-ids.js';
import type { Issue } from '../validation/issue.js';
import { checkBarcodes } from './lint-barcodes.js';
import { checkColors } from './lint-colors.js';
import { checkFontSizes } from './lint-font-sizes.js';

/**
 * 帳票定義の点検（lint）。形式としては正しいが、印刷して困りやすい書き方を警告で知らせる。
 * 基準はプリンタの確認（docs/printer-check.md）で決めた値を、オプションで渡す。
 *
 * | code | 内容 |
 * |---|---|
 * | lint.small_font | 文字が小さすぎる（縮小の下限・表の列・ページ番号・透かしを含む。lint-font-sizes.ts） |
 * | lint.barcode_module | dpi を渡したとき、バーコードの moduleMm がない・ドットの整数倍でない（lint-barcodes.ts） |
 * | lint.quiet_zone | 1次元バーコードの左右に、読み取りに要る余白がない（lint-barcodes.ts） |
 * | lint.color_on_monochrome | 白黒のプリンタで、色のついた文字・線・塗りを使っている（lint-colors.ts） |
 */

export interface LintOptions {
  /** 読める最も小さい文字（pt）。省略すると DEFAULT_LINT_MIN_FONT_PT。 */
  readonly minFontPt?: number | undefined;
  /** ラベルプリンタの解像度（dpi）。書くとバーコードのモジュールの幅を確かめる。 */
  readonly dpi?: number | undefined;
  /** 白黒のプリンタで刷るか。true なら色を使う書き方を知らせる。 */
  readonly isMonochrome?: boolean | undefined;
}

/** 読める最も小さい文字（pt）の既定。プリンタの確認（docs/printer-check.md）の目安。 */
export const DEFAULT_LINT_MIN_FONT_PT = 6;

/**
 * 帳票定義を点検する。文字の大きさ・バーコード・色の順に、見つけた警告をすべて返す。
 *
 * @example lintDefinition(definition, { dpi: 203, isMonochrome: true }) // [{ severity: 'warning', code: 'lint.barcode_module', … }]
 */
export function lintDefinition(definition: FormDefinition, options: LintOptions = {}): Issue[] {
  const visits = walkComponents(definition);
  const minFontPt = options.minFontPt ?? DEFAULT_LINT_MIN_FONT_PT;
  const issues = [
    ...checkFontSizes(definition, visits, minFontPt),
    ...checkBarcodes(definition, visits, options.dpi),
    ...(options.isMonochrome === true ? checkColors(definition, visits) : []),
  ];
  return withComponentIds(issues, definition);
}
