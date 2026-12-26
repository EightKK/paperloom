import type { HeaderCellSpan } from '@paperloom/core';

/**
 * 表のセルに付ける名前（data-pl-cell）。描画の記録（diagnostics/trace-tables.ts）と帳票プレビューが、要素とセルを
 * 結び付けるのに使う。
 */

/** 列のセル。下段は末尾に -lower を付ける。 */
export function cellKeyOf(row: string, columnIndex: number, isLower: boolean): string {
  return `${row}-${columnIndex}${isLower ? '-lower' : ''}`;
}

/**
 * 横に結合したセル。row は一覧の行（fixedTable ではページの中の行）、styleIndex は行の書式（rowStyles）の番号、index は
 * その mergedCells の中の順番。
 */
export function mergedCellKeyOf(row: number, styleIndex: number, index: number): string {
  return `merged-${row}-${styleIndex}-${index}`;
}

const HEADER_GROUP = /^\/headerGroups\/(\d+)\/(\d+)$/;

/**
 * 見出しのセル。列の見出しは header-列、まとめの見出しは header-group-段-順番。
 *
 * @example headerCellKeyOf({ pointer: '/headerGroups/0/1', column: 3 }) // 'header-group-0-1'
 */
export function headerCellKeyOf({
  pointer,
  column,
}: Pick<HeaderCellSpan, 'pointer' | 'column'>): string {
  const group = HEADER_GROUP.exec(pointer);
  return group === null
    ? cellKeyOf('header', column, pointer.endsWith('/lower'))
    : `header-group-${group[1]}-${group[2]}`;
}
