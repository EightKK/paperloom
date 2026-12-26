import type { PositionMm } from '../definition/geometry.js';
import type { RenderScope } from '../values/render-scope.js';

/**
 * 描画する1ページ分の情報。flow の帳票では、1件の印字データ全体が1つの RenderPage になり、
 * 実際の改ページはブラウザが行う（ADR 0001）。
 */
export interface RenderPage {
  /** 描画側の key に使う、ページを一意に表す文字列。 */
  readonly key: string;
  readonly scope: RenderScope;
  /** labelSheet の帳票で、このページ（用紙1枚）に並べるラベル。それ以外の帳票では undefined。 */
  readonly labels?: readonly RenderLabel[];
}

/** ラベル用紙に並べる1枚のラベル。位置は描ける領域の左上からの距離。 */
export interface RenderLabel extends PositionMm {
  readonly key: string;
  readonly scope: RenderScope;
  /** 用紙の何番目の面か（0から。使用済みの面も数える）。 */
  readonly slotIndex: number;
}
