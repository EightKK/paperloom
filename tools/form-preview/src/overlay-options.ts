import type { Issue, ResolvedOverride, ResolvedPart } from '@paperloom/core';
import type { OverlayItem } from './inspect/measure-sheet.js';

/** 帳票に重ねて表示するものの切り替え。 */
export interface OverlayOptions {
  /** 文字・バーコード・画像・表の枠。 */
  readonly outlines: boolean;
  /** 枠の札（項目名）。 */
  readonly labels: boolean;
  /** 札に入る文字数の目安を付けるか。 */
  readonly capacity: boolean;
  /** 表のセルの枠。 */
  readonly cells: boolean;
  /** box・stack・row と線・四角形の枠。 */
  readonly structure: boolean;
}

export const DEFAULT_OVERLAY_OPTIONS: OverlayOptions = {
  outlines: true,
  labels: true,
  capacity: true,
  cells: true,
  structure: false,
};

/** 画面で選んだ部品。どの帳票のどの描画結果かを持つ。 */
export interface SelectedComponent {
  readonly formTitle: string;
  readonly cardKey: string;
  readonly item: OverlayItem;
  /** 同じ帳票に描いたすべての部品。同じ部品のほかのページ・行や、セルから表へ選び直すのに使う。 */
  readonly items: readonly OverlayItem[];
  /** 描画の診断。 */
  readonly issues: readonly Issue[];
  /** 帳票定義に組み込んだ共通部品。選んだ部品が、どの共通部品のものかを調べるのに使う。 */
  readonly parts: readonly ResolvedPart[];
  /** 派生定義で変えた部品の属性。 */
  readonly overrides: readonly ResolvedOverride[];
}
