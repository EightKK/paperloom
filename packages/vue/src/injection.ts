import type { Component, NamedFormats, Placement, RenderScope } from '@paperloom/core';
import { inject, type InjectionKey, type PropType } from 'vue';

/**
 * 画像などの参照先（相対パス）を、表示に使えるURLにする関数。利用側のアプリが渡す。
 * 見つからないときは undefined を返す。ライブラリ自身は通信しない（開発標準 11章）。
 */
export type AssetResolver = (path: string) => string | undefined;

/** 印刷するときに内容をずらす距離（mm）。正の値で右・下へずらす。 */
export interface PrintOffset {
  readonly xMm: number;
  readonly yMm: number;
}

/** 1ページを描くあいだ、部品が参照する値。 */
export interface RenderContext {
  readonly scope: RenderScope;
  readonly resolveAsset: AssetResolver;
  /** fixedRows の帳票の、1ページの行数。それ以外の帳票では 0。 */
  readonly rowsPerPage: number;
  /** 帳票定義の formats（名前を付けた書式）。 */
  readonly formats: NamedFormats;
  /** 帳票定義の texts（名前を付けた文言）。表の列の見出しに使う。 */
  readonly texts: Readonly<Record<string, string>>;
}

export const renderContextKey: InjectionKey<RenderContext> = Symbol('paperloom.renderContext');

/**
 * 描画の入力のうち、文字の並び（枠の大きさ・書体）に関わるもの（帳票定義・印字データ・書体など）を読む関数。
 * PaperloomDocument が渡す。文字の縮小（useShrinkToFit）は、これが変わったら計り直す。
 * 枠の幅や書体は、その部品の値が同じでも帳票全体の書体や隣の部品（row の中の幅）で変わるため、
 * 部品ごとに見張るより確実に拾える。
 */
export const layoutInputsKey: InjectionKey<() => unknown> = Symbol('paperloom.layoutInputs');

export function useRenderContext(): RenderContext {
  const context = inject(renderContextKey);
  if (context === undefined) {
    throw new Error('部品は FormSheet の中で使ってください');
  }
  return context;
}

/** すべての部品の描画コンポーネントが受け取る props。 */
export function nodeProps<T extends Component>() {
  return {
    node: { type: Object as PropType<T>, required: true },
    /** 帳票定義の中の場所（JSON Pointer）。診断結果に使う。 */
    path: { type: String, required: true },
    placement: { type: String as PropType<Placement>, required: true },
  } as const;
}
