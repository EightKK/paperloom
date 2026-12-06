import type { FormDefinition } from '@paperloom/core';

/**
 * 帳票の見出しに出す要約（用紙の大きさ・ページの分け方・印字データの件数・描いた面の数）。
 *
 * @param sheetCount 描いた用紙の数（ページ、ラベル用紙の枚数）
 * @example formSummaryOf(definition, 3, 2) // '210×297mm · flow · 3件 · 2面'
 */
export function formSummaryOf(
  definition: Pick<FormDefinition, 'paper' | 'pagination'>,
  recordCount: number,
  sheetCount: number,
): string {
  const { paper, pagination } = definition;
  return `${paper.widthMm}×${paper.heightMm}mm · ${pagination.mode} · ${recordCount}件 · ${sheetCount}面`;
}
