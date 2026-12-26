import {
  DEFAULTS,
  ownValue,
  resolveLabel,
  type FixedTableComponent,
  type FormDefinition,
  type TableComponent,
} from '@paperloom/core';
import { describeComponent, type ComponentSummary } from './describe-component.js';
import { valueAtPointer } from './json-pointer.js';
import { CELL_TYPE_LABELS } from './labels.js';
import { listFieldLabelOf } from './reference-label.js';
import type { TextFit, TextStyleSummary } from './text-style-summary.js';

/** 表のセルの、表の中の位置。 */
export interface CellAddress {
  readonly kind: 'header' | 'headerGroup' | 'groupHeader' | 'cell' | 'mergedCell';
  /** このページの何行目か（0 から）。グループの見出しでは最初の行、列の見出しでは undefined。 */
  readonly rowOnPage: number | undefined;
  /** まとめの見出しの段か、横に結合したセルの行の書式（rowStyles）の番号。ほかのセルでは書かない。 */
  readonly listIndex?: number;
  /** 列の番号。まとめの見出しと結合したセルでは、書いてある順番。グループの見出しは列をまたぐので 0。 */
  readonly columnIndex: number;
  /** 2段の明細の下段か。 */
  readonly isLower: boolean;
}

const CELL_KEY = /^(?:(header)|(?:cell|barcode)-(\d+))-(\d+)(-lower)?$/;
const GROUP_KEY = /^group-(\d+)$/;
const HEADER_GROUP_KEY = /^header-group-(\d+)-(\d+)$/;
const MERGED_KEY = /^merged-(\d+)-(\d+)-(\d+)$/;

/**
 * 描いたセルに付いた名前（data-pl-cell）を読む。見出しは header-列、行は cell-行-列（バーコードは barcode-行-列）、
 * 下段は末尾に -lower が付く。まとめの見出しは header-group-段-順番、横に結合したセルは merged-行-書式-順番、
 * グループの見出しは group-最初の行。明細のない表の文言（empty）は列のセルではないので undefined。
 *
 * @example parseCellKey('cell-2-0-lower') // { kind: 'cell', rowOnPage: 2, columnIndex: 0, isLower: true }
 */
export function parseCellKey(key: string): CellAddress | undefined {
  const group = GROUP_KEY.exec(key);
  if (group !== null) {
    return { kind: 'groupHeader', rowOnPage: Number(group[1]), columnIndex: 0, isLower: false };
  }
  const match = CELL_KEY.exec(key);
  if (match === null) return parseSpanKey(key);
  const [, header, row, column, lower] = match;
  return {
    kind: header === undefined ? 'cell' : 'header',
    rowOnPage: row === undefined ? undefined : Number(row),
    columnIndex: Number(column),
    isLower: lower !== undefined,
  };
}

/** 列をまたぐセル（まとめの見出しと、横に結合したセル）の名前を読む。 */
function parseSpanKey(key: string): CellAddress | undefined {
  const headerGroup = HEADER_GROUP_KEY.exec(key);
  if (headerGroup !== null) {
    const [listIndex, columnIndex] = headerGroup.slice(1).map(Number);
    if (listIndex === undefined || columnIndex === undefined) return undefined;
    return { kind: 'headerGroup', rowOnPage: undefined, listIndex, columnIndex, isLower: false };
  }
  const [rowOnPage, listIndex, columnIndex] = (MERGED_KEY.exec(key) ?? []).slice(1).map(Number);
  if (listIndex === undefined || columnIndex === undefined) return undefined;
  return { kind: 'mergedCell', rowOnPage, listIndex, columnIndex, isLower: false };
}

/** セルの定義の場所。描画の記録（schema/render-trace.schema.json）の path と同じ形にする。 */
export function cellPathOf(
  tablePath: string,
  { kind, listIndex, columnIndex, isLower }: CellAddress,
): string {
  if (kind === 'groupHeader') return `${tablePath}/group/header`;
  if (kind === 'headerGroup') {
    return `${tablePath}/headerGroups/${listIndex}/${columnIndex}/header`;
  }
  if (kind === 'mergedCell') {
    return `${tablePath}/rowStyles/${listIndex}/mergedCells/${columnIndex}`;
  }
  const column = `${tablePath}/columns/${columnIndex}${isLower ? '/lower' : ''}`;
  return kind === 'header' ? `${column}/header` : column;
}

/** セルの種類の名前（描画の記録の type と同じ）。 */
const CELL_TYPES = {
  header: 'headerCell',
  headerGroup: 'headerCell',
  groupHeader: 'groupHeader',
  cell: 'cell',
  mergedCell: 'cell',
} as const;

/** 表のセル1つを説明する。表や列がなければ undefined。 */
export function describeCell(
  definition: FormDefinition,
  tablePath: string,
  address: CellAddress,
): ComponentSummary | undefined {
  const table = describeComponent(definition, tablePath);
  if (table?.type !== 'table' && table?.type !== 'fixedTable') return undefined;
  const component = valueAtPointer(definition, tablePath) as TableComponent | FixedTableComponent;
  const target = targetOf(component, address);
  if (target === undefined) return undefined;
  const type = CELL_TYPES[address.kind];
  const common = {
    path: cellPathOf(tablePath, address),
    tablePath,
    type,
    typeLabel: CELL_TYPE_LABELS[type],
    id: undefined,
    description: undefined,
    geometry: {},
    columns: [],
    json: Object.fromEntries(Object.entries(target)),
  } as const;
  if ('header' in target && type === 'headerCell') {
    const text = resolveLabel(target.header, definition.texts ?? {});
    // 見出しの書体の太さと大きさは描画が決めるので、設定は出さず、描いた文字の大きさだけを見せる。
    return { ...common, content: { kind: 'text', text }, textStyle: undefined };
  }
  if (!('field' in target)) return undefined;
  return {
    ...common,
    content: fieldContentOf(definition, component.source, target.field),
    textStyle:
      'barcode' in target || 'image' in target
        ? undefined
        : cellTextStyleOf(table.textStyle, target, type === 'groupHeader'),
  };
}

/** 一覧の行の項目を描くセルの、項目名と見出し。 */
function fieldContentOf(
  { inputs }: FormDefinition,
  source: string,
  field: string,
): ComponentSummary['content'] {
  const label = listFieldLabelOf(inputs, field, source);
  const valueType = ownValue(ownValue(inputs.lists, source)?.fields, field)?.type;
  return { kind: 'field', reference: field, label, valueType };
}

/** セルの設定が書いてある場所（列・下段・まとめの見出し・結合したセル・グループの見出し）。 */
function targetOf(
  table: TableComponent | FixedTableComponent,
  { kind, listIndex = 0, columnIndex, isLower }: CellAddress,
) {
  if (kind === 'groupHeader') return 'group' in table ? table.group?.header : undefined;
  if (kind === 'headerGroup') return table.headerGroups?.[listIndex]?.[columnIndex];
  if (kind === 'mergedCell') return table.rowStyles?.[listIndex]?.mergedCells?.[columnIndex];
  const column = table.columns[columnIndex];
  return isLower ? column?.lower : column;
}

/** セルの文字の設定。表全体の設定に、列の揃えと収め方を重ねる。 */
function cellTextStyleOf(
  tableStyle: TextStyleSummary | undefined,
  column: {
    readonly field: string;
    readonly align?: TextStyleSummary['align'];
    readonly fit?: TextFit;
    readonly bold?: boolean;
  },
  isGroupHeader: boolean,
): TextStyleSummary | undefined {
  if (tableStyle === undefined) return undefined;
  return {
    ...tableStyle,
    bold: isGroupHeader ? (column.bold ?? DEFAULTS.tableGroupHeaderBold) : tableStyle.bold,
    align: column.align ?? DEFAULTS.horizontalAlign,
    fit: column.fit ?? tableStyle.fit,
  };
}
