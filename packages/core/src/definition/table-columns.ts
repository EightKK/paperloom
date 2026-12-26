import type {
  FixedTableColumn,
  FixedTableComponent,
  FixedTableMergedCell,
  TableColumn,
  TableComponent,
  TableLowerCell,
  TableMergedCell,
} from './components.js';

/**
 * 表の列の段（2段の明細）。lower を書いた列は上段（列そのもの）と下段（lower）の2つの段を持つ。
 * 列の項目を読む処理（参照・書式・文字の検証、試験データの生成、描画）が、上段と下段を同じように扱えるようにする。
 */

/** 列の1つの段のうち、値と見出しに関わる項目。上段（列そのもの）も下段（lower）もこの形を持つ。 */
export type ColumnCell = TableLowerCell;

/** 列の1つの段と、列からその段への JSON Pointer の続き（上段は ''、下段は '/lower'）。 */
export interface ColumnCellPart {
  readonly cell: ColumnCell;
  readonly pointer: '' | '/lower';
}

/**
 * 列の段を、上段・下段の順に返す。lower のない列は上段だけ。
 *
 * @param column 表（table・fixedTable）の列
 * @returns 段と、列からその段への JSON Pointer の続き
 * @example columnCellsOf({ header: 'コード', field: 'code', weight: 1, lower: { header: '品名', field: 'name' } })
 * // [{ cell: 列, pointer: '' }, { cell: lower, pointer: '/lower' }]
 */
export function columnCellsOf(column: TableColumn | FixedTableColumn): ColumnCellPart[] {
  return column.lower === undefined
    ? [{ cell: column, pointer: '' }]
    : [
        { cell: column, pointer: '' },
        { cell: column.lower, pointer: '/lower' },
      ];
}

/** 表の中の1つの段と、表からその段への JSON Pointer の続き（例：'/columns/0/lower'）。 */
export interface TableCellPart {
  readonly cell: ColumnCell;
  readonly pointer: string;
}

/**
 * 表のすべての列の段を、列の順に、列の中は上段・下段の順に返す。検証の結果を段の場所で知らせるのに使う。
 *
 * @example tableCellsOf(table).map(({ pointer }) => pointer) // ['/columns/0', '/columns/0/lower', '/columns/1']
 */
export function tableCellsOf(table: TableComponent | FixedTableComponent): TableCellPart[] {
  const columns: readonly (TableColumn | FixedTableColumn)[] = table.columns;
  return columns.flatMap((column, index) =>
    columnCellsOf(column).map(({ cell, pointer }) => ({
      cell,
      pointer: `/columns/${index}${pointer}`,
    })),
  );
}

/** 表の行の値を、書式を当てて文字にする指定（列の段・グループの見出し・横に結合したセルに共通の項目）。 */
export type RowTextSpec = Omit<ColumnCell, 'header' | 'align'>;

/** 表の中の、行の値を文字にする1つの場所と、表からその場所への JSON Pointer の続き。 */
export interface RowTextPart {
  readonly cell: RowTextSpec;
  readonly pointer: string;
}

/**
 * 表のすべての列の段と、グループの見出しと、横に結合したセル。書式の検証や試験データの日付のように、見出しの文言（header）を使わずに、
 * 行の値の描き方だけを見る処理で使う。
 *
 * @example rowTextPartsOf(table).map(({ pointer }) => pointer) // ['/columns/0', '/columns/1', '/group/header']
 */
export function rowTextPartsOf(table: TableComponent | FixedTableComponent): RowTextPart[] {
  const header = table.type === 'table' ? table.group?.header : undefined;
  return [
    ...tableCellsOf(table),
    ...(header === undefined ? [] : [{ cell: header, pointer: '/group/header' }]),
    ...mergedCellsOf(table),
  ];
}

/** 行の書式で横に結合したセルと、表からその場所への JSON Pointer の続き。 */
export interface MergedCellPart {
  readonly cell: TableMergedCell | FixedTableMergedCell;
  readonly pointer: string;
}

/**
 * 表のすべての行の書式の、横に結合したセル。
 *
 * @example mergedCellsOf(table).map(({ pointer }) => pointer) // ['/rowStyles/0/mergedCells/0']
 */
export function mergedCellsOf(table: TableComponent | FixedTableComponent): MergedCellPart[] {
  return (table.rowStyles ?? []).flatMap(({ mergedCells }, styleIndex) =>
    (mergedCells ?? []).map((cell, index) => ({
      cell,
      pointer: `/rowStyles/${styleIndex}/mergedCells/${index}`,
    })),
  );
}

/**
 * 表が2段の明細か（lower を書いた列が1つでもあるか）。2段の明細では、lower のない列は上下2段をつないだ
 * 1つのセルになる。
 *
 * @example hasLowerCells({ type: 'table', source: 'lines', columns: [{ header: '品名', field: 'name', weight: 1 }] }) // false
 */
export function hasLowerCells(table: TableComponent | FixedTableComponent): boolean {
  const columns: readonly (TableColumn | FixedTableColumn)[] = table.columns;
  return columns.some((column) => column.lower !== undefined);
}
