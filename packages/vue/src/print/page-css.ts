import { DEFAULTS, fontFamilyOf, type FormDefinition, type PageNumber } from '@paperloom/core';
import { mm, pt } from '../layout/css-units.js';

/**
 * 印刷用の @page の CSS を作る。用紙の大きさと余白、flow の帳票ではページ番号を指定する。
 * ページ番号は余白の領域（@bottom-right など）に描く。Chrome 131 以降で使える（ADR 0001）。
 */

export interface PageCssOptions {
  /** ページ番号のフォント。余白の領域では帳票の CSS 変数を参照できないので、名前で渡す。 */
  readonly fontFamily?: string;
}

export const DEFAULT_FONT_FAMILY = '"BIZ UDGothic", "Noto Sans JP", sans-serif';

export function buildPageCss(
  definition: Pick<FormDefinition, 'paper' | 'pagination' | 'font'>,
  options: PageCssOptions = {},
): string {
  const { widthMm, heightMm, marginMm } = definition.paper;
  const pageBox = `size: ${mm(widthMm)} ${mm(heightMm)}; margin: ${mm(marginMm)};`;
  const pageNumber =
    definition.pagination.mode === 'flow' ? definition.pagination.pageNumber : undefined;
  if (pageNumber === undefined) {
    return `@page { ${pageBox} }`;
  }
  // ページ番号は帳票全体の書体にそろえる。
  const fontFamily =
    definition.font === undefined
      ? (options.fontFamily ?? DEFAULT_FONT_FAMILY)
      : fontFamilyOf(definition.font);
  return `@page { ${pageBox} ${pageNumberRule(pageNumber, fontFamily)} }`;
}

function pageNumberRule(pageNumber: PageNumber, fontFamily: string): string {
  const content =
    (pageNumber.format ?? DEFAULTS.pageNumberFormat) === 'current'
      ? 'counter(page)'
      : 'counter(page) " / " counter(pages)';
  const fontPt = pageNumber.fontPt ?? DEFAULTS.pageNumberFontPt;
  const color = pageNumber.color ?? DEFAULTS.pageNumberColor;
  return `@${pageNumber.position} { content: ${content}; font-family: ${fontFamily}; font-size: ${pt(fontPt)}; color: ${color}; }`;
}
