import type { Issue } from '@paperloom/core';
import { MM_PER_PX } from '../layout/css-units.js';
import { scaleOf } from './page-overflow.js';

/**
 * 改ページの指定（group・rowBreaks）がある表で、1行だけで1ページに収まらない行を render.row_too_tall（エラー）にする。
 * 分けて描くと、グループの見出しと小計を同じページに置くという指定の意味がなくなるため、発行してはいけない誤りとして
 * 知らせる（ADR 0016）。指定のない表では、文字の行の境で分けて描くので知らせない。Java（FlowTablePages）も同じ行を
 * 同じ文で知らせる。
 */

/** TableNode.vue が、確かめる表に付ける印。改ページするのは flow の帳票だけ。 */
const TABLE_SELECTOR = '.pl-sheet--flow [data-pl-check="row-height"]';
/** 計測の丸めとして許す長さ（mm）。page-overflow.ts と同じ値。 */
const TOLERANCE_MM = 0.1;

export function collectTallTableRows(root: HTMLElement): Issue[] {
  return Array.from(root.querySelectorAll<HTMLTableElement>(TABLE_SELECTOR)).flatMap((table) => {
    const sheet = table.closest<HTMLElement>('.pl-sheet');
    const pageMm = parseFloat(sheet?.style.getPropertyValue('--pl-content-height') ?? '');
    if (Number.isNaN(pageMm)) return [];
    const mmPerPx = MM_PER_PX / scaleOf(table, table.getBoundingClientRect());
    const heightOf = (element: Element | null): number =>
      (element?.getBoundingClientRect().height ?? 0) * mmPerPx;
    const columnHeaderMm = heightOf(table.tHead);
    const index = rowElementsOf(table).findIndex((rows) => {
      const own = rows[0]?.closest('table') ?? table;
      const groupHeaderMm = own === table ? 0 : heightOf(own.tHead);
      const rowMm = rows.reduce((total, row) => total + heightOf(row), 0);
      return columnHeaderMm + groupHeaderMm + rowMm > pageMm + TOLERANCE_MM;
    });
    return index < 0 ? [] : [tallRowIssue(table.getAttribute('data-pl-path') ?? '', index)];
  });
}

/** 一覧の行のセル。すべての列を横に結合した行には、列のセル（cell-）がない。 */
const ROW_CELL_SELECTOR = 'td[data-pl-cell^="cell-"], td[data-pl-cell^="merged-"]';

/** 一覧の1行ごとの tr（2段の明細では上段と下段）。 */
function rowElementsOf(table: HTMLTableElement): Element[][] {
  const rows: Element[][] = [];
  for (const cell of Array.from(table.querySelectorAll(ROW_CELL_SELECTOR))) {
    const index = Number(cell.getAttribute('data-pl-cell')?.split('-')[1]);
    const row = cell.parentElement;
    const known = (rows[index] ??= []);
    if (row !== null && !known.includes(row)) known.push(row);
  }
  return rows;
}

function tallRowIssue(path: string, rowIndex: number): Issue {
  return {
    severity: 'error',
    code: 'render.row_too_tall',
    path,
    message: `一覧の ${rowIndex + 1} 行目が、1行だけで1ページに収まりません。改ページの指定（group・rowBreaks）がある表では、見出しを除いた1ページの高さに収まる長さにしてください`,
  };
}
