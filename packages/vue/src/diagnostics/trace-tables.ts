import {
  columnCellsOf,
  headerCellSpansOf,
  isMergedColumn,
  ownValue,
  resolveRowValue,
  rowStyleIndexOf,
  type FixedTableColumn,
  type FixedTableComponent,
  type Row,
  type TableColumn,
  type TableComponent,
  type TraceEntry,
} from '@paperloom/core';
import { fixedTableBodyOf } from '../layout/fixed-table-body.js';
import { headerCellKeyOf, mergedCellKeyOf } from '../layout/table-cell-keys.js';
import {
  componentIdOf,
  displayTextOf,
  encodedValueOf,
  hasRenderError,
  hiddenEntry,
  shownEntry,
  sourceOf,
  type TraceArea,
} from './trace-area.js';

/**
 * 表の見出しと行のセルの記録。セルの要素は、FixedTableNode.vue・TableNode.vue が付ける data-pl-cell
 * （layout/table-cell-keys.ts の header-列・header-group-段-順番・cell-行-列・merged-行-書式-順番のほか、group-最初の行、
 * barcode-行-列。下段は末尾に -lower）で見分ける。
 */

type TableNode = TableComponent | FixedTableComponent;
type CellElements = ReadonlyMap<string, Element>;

/** 1つのセルを記録するのに要るもの。 */
interface CellTarget {
  readonly table: TableNode;
  readonly path: string;
  readonly element: Element | undefined;
}

export function traceFixedTableCells(
  area: TraceArea,
  table: FixedTableComponent,
  path: string,
  element: Element,
): TraceEntry[] {
  const cells = cellElementsOf(element);
  const page = area.scope.page;
  const rows = page?.rows ?? [];
  const { hidden } = fixedTableBodyOf(table, rows, area.formats);
  return [
    ...traceHeader(area, table, path, cells),
    ...rows.flatMap((row, index) => {
      const rowIndex = (page?.firstRowIndex ?? 0) + index;
      return traceRow(area, table, path, cells, row, index, rowIndex, hidden[index] ?? []);
    }),
  ];
}

export function traceTableCells(
  area: TraceArea,
  table: TableComponent,
  path: string,
  element: Element,
): TraceEntry[] {
  const cells = cellElementsOf(element);
  const rows = ownValue(area.scope.lists, table.source) ?? [];
  const empty = cells.get('empty');
  return [
    ...traceHeader(area, table, path, cells),
    ...traceGroupHeaders(area, table, path, cells, rows),
    ...rows.flatMap((row, index) => traceRow(area, table, path, cells, row, index, index, [])),
    ...(empty === undefined
      ? []
      : [
          shownEntry(area, `${path}/emptyText`, 'emptyText', {
            ...componentIdOf(table),
            ...cellTextDetails(area, empty),
          }),
        ]),
  ];
}

function cellElementsOf(table: Element): CellElements {
  return new Map(
    Array.from(table.querySelectorAll('[data-pl-cell]'), (cell) => [
      cell.getAttribute('data-pl-cell') ?? '',
      cell,
    ]),
  );
}

function traceHeader(
  area: TraceArea,
  table: TableNode,
  path: string,
  cells: CellElements,
): TraceEntry[] {
  const entryOf = (cellPath: string, key: string): TraceEntry[] => {
    const element = cells.get(key);
    // 見出しの高さを 0 にした表は、見出しを持たない。
    if (element === undefined) return [];
    const details = { ...componentIdOf(table), ...cellTextDetails(area, element) };
    return [shownEntry(area, cellPath, 'headerCell', withCellOverflow(area, element, details))];
  };
  return headerCellSpansOf(table).flatMap((span) =>
    entryOf(`${path}${span.pointer}/header`, headerCellKeyOf(span)),
  );
}

/** グループの見出し。ブラウザの記録は改ページの前のものなので、次のページでもう一度描く見出しは含まない。 */
function traceGroupHeaders(
  area: TraceArea,
  table: TableComponent,
  path: string,
  cells: CellElements,
  rows: readonly Row[],
): TraceEntry[] {
  const field = table.group?.header.field;
  if (field === undefined) return [];
  const headerPath = `${path}/group/header`;
  return rows.flatMap((row, rowIndex) => {
    const element = cells.get(`group-${rowIndex}`);
    if (element === undefined) return [];
    const source = cellSource(area, { table, path: headerPath, element }, row, rowIndex, field);
    const details = { ...source, ...cellTextDetails(area, element) };
    return [shownEntry(area, headerPath, 'groupHeader', details)];
  });
}

function traceRow(
  area: TraceArea,
  table: TableNode,
  path: string,
  cells: CellElements,
  row: Row,
  rowOnPage: number,
  rowIndex: number,
  repeated: readonly boolean[],
): TraceEntry[] {
  const target = { area, table, path, row, rowIndex };
  const styleIndex = rowStyleIndexOf(table.rowStyles, row);
  const mergedCells = table.rowStyles?.[styleIndex]?.mergedCells;
  const columnCells = table.columns.flatMap((column, index) => {
    if (isMergedColumn(mergedCells, index)) return mergedColumnEntries(target, index);
    const key = `cell-${rowOnPage}-${index}`;
    const cellPath = `${path}/columns/${index}`;
    const upperElement = cells.get(key) ?? cells.get(`barcode-${rowOnPage}-${index}`);
    const isRepeated = repeated[index] === true;
    const upper = { table, path: cellPath, element: upperElement };
    const cellOf = upperCellTracerOf(column);
    const upperEntry = cellOf(area, upper, row, rowIndex, column.field, isRepeated);
    if (column.lower === undefined) return [upperEntry];
    const lower = { table, path: `${cellPath}/lower`, element: cells.get(`${key}-lower`) };
    return [upperEntry, textCell(area, lower, row, rowIndex, column.lower.field, isRepeated)];
  });
  const merged = (mergedCells ?? []).map(({ field }, index) => {
    const cellPath = `${path}/rowStyles/${styleIndex}/mergedCells/${index}`;
    const element = cells.get(mergedCellKeyOf(rowOnPage, styleIndex, index));
    return textCell(area, { table, path: cellPath, element }, row, rowIndex, field, false);
  });
  return [...columnCells, ...merged];
}

/** 横に結合したセルの範囲に入って、描かない列（上段と下段）。 */
function mergedColumnEntries(
  {
    area,
    table,
    path,
    row,
    rowIndex,
  }: Omit<CellTarget, 'element'> & {
    readonly area: TraceArea;
    readonly row: Row;
    readonly rowIndex: number;
  },
  index: number,
): TraceEntry[] {
  const column = table.columns[index];
  if (column === undefined) return [];
  const cellPath = `${path}/columns/${index}`;
  return columnCellsOf(column).map(({ cell, pointer }) => {
    const target = { table, path: `${cellPath}${pointer}`, element: undefined };
    const source = cellSource(area, target, row, rowIndex, cell.field);
    return hiddenEntry(area, target.path, 'cell', 'merged', source);
  });
}

function cellSource(
  area: TraceArea,
  target: CellTarget,
  row: Row,
  rowIndex: number,
  field: string,
) {
  return {
    ...componentIdOf(target.table),
    rowIndex,
    ...sourceOf(area, field, (name) => resolveRowValue(row, name)),
  };
}

/** 行のセル1つを記録する関数。 */
type CellTracer = (
  area: TraceArea,
  target: CellTarget,
  row: Row,
  rowIndex: number,
  field: string,
  isRepeated: boolean,
) => TraceEntry;

/** 列の上段のセルを、描くもの（文字・バーコード・画像）に合わせて記録する関数。 */
function upperCellTracerOf(column: TableColumn | FixedTableColumn): CellTracer {
  if (column.barcode !== undefined) return barcodeCell;
  return 'image' in column && column.image !== undefined ? imageCell : textCell;
}

function textCell(
  area: TraceArea,
  target: CellTarget,
  row: Row,
  rowIndex: number,
  field: string,
  isRepeated: boolean,
): TraceEntry {
  const source = cellSource(area, target, row, rowIndex, field);
  const { element } = target;
  if (element === undefined) {
    return hiddenEntry(area, target.path, 'cell', isRepeated ? 'repeated' : 'emptyValue', source);
  }
  const details = { ...source, ...cellTextDetails(area, element) };
  return shownEntry(area, target.path, 'cell', withCellOverflow(area, element, details));
}

/** バーコードのセル。table では td の中に、fixedTable では表の上に直接、バーコードの部品を置く。 */
function barcodeCell(
  area: TraceArea,
  target: CellTarget,
  row: Row,
  rowIndex: number,
  field: string,
  isRepeated: boolean,
): TraceEntry {
  const source = cellSource(area, target, row, rowIndex, field);
  const barcode = target.element?.matches('.pl-barcode')
    ? target.element
    : target.element?.querySelector('.pl-barcode');
  if (barcode === undefined || barcode === null) {
    return hiddenEntry(area, target.path, 'cell', isRepeated ? 'repeated' : 'emptyValue', source);
  }
  if (hasRenderError(barcode)) {
    return hiddenEntry(area, target.path, 'cell', 'renderError', source);
  }
  return shownEntry(area, target.path, 'cell', {
    ...source,
    ...displayTextOf(area, encodedValueOf(barcode)),
    boundsMm: area.measure.boundsOf(barcode),
  });
}

/** 画像のセル。td の中に画像の部品を置く。image 部品の記録と同じく、描いた文字（displayText）は持たない。 */
function imageCell(
  area: TraceArea,
  target: CellTarget,
  row: Row,
  rowIndex: number,
  field: string,
): TraceEntry {
  const source = cellSource(area, target, row, rowIndex, field);
  const image = target.element?.querySelector('.pl-image') ?? undefined;
  if (image === undefined) return hiddenEntry(area, target.path, 'cell', 'emptyValue', source);
  if (hasRenderError(image)) return hiddenEntry(area, target.path, 'cell', 'renderError', source);
  return shownEntry(area, target.path, 'cell', {
    ...source,
    boundsMm: area.measure.boundsOf(image),
  });
}

function cellTextDetails(area: TraceArea, element: Element): Partial<TraceEntry> {
  return {
    ...displayTextOf(area, element.textContent),
    // fixedTable のセルは、縮めた大きさを中の要素に付ける（CellText.vue）。
    fontPt: area.measure.fontPtOf(element.firstElementChild ?? element),
    boundsMm: area.measure.boundsOf(element),
  };
}

/** はみ出しを確かめるセル（data-pl-check）だけ、はみ出した長さを足す。table のセルは折り返して伸びるので測らない。 */
function withCellOverflow<T extends object>(
  area: TraceArea,
  element: Element,
  details: T,
): T & Pick<TraceEntry, 'overflowMm'> {
  const content = element.firstElementChild;
  if (!element.hasAttribute('data-pl-check')) return details;
  const overflowMm =
    element instanceof HTMLElement && content instanceof HTMLElement
      ? area.measure.textOverflowOf(element, content)
      : null;
  return { ...details, overflowMm };
}
