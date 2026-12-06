import { fontFamilyOf, type FontKey } from '@paperloom/core';

/** 部品の font を CSS の font-family にする。省略なら親（帳票全体の書体）を引き継ぐ。 */
export function fontFamilyStyle(font: FontKey | undefined): string | undefined {
  return font === undefined ? undefined : fontFamilyOf(font);
}
