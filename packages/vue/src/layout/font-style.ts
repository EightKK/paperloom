import { fontFamilyOf, type FontKey } from '@paperloom/core';

/** 通常と太字の太さ。書体は、この2つの太さだけを読み込む前提にしている。 */
const REGULAR_WEIGHT = 400;
const BOLD_WEIGHT = 700;

/** 太字にするかを CSS の font-weight にする。 */
export function fontWeightOf(isBold: boolean): number {
  return isBold ? BOLD_WEIGHT : REGULAR_WEIGHT;
}

/** 部品の font を CSS の font-family にする。省略なら親（帳票全体の書体）を引き継ぐ。 */
export function fontFamilyStyle(font: FontKey | undefined): string | undefined {
  return font === undefined ? undefined : fontFamilyOf(font);
}
