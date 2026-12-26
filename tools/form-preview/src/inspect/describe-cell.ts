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
  readonly kind: 'header' | 'groupHeader' | 'cell';
  /** このページの何行目か（0 から）。グループの見出しでは最初の行、列の見出しでは undefined。 */
  readonly rowOnPage: number | undefined;
  /** 列の番号。グループの見出しは列をまたぐので 0。 */
  readonly columnIndex: number;
  /** 2段の明細の下段か。 */
  readonly isLower: boolean;
}

const CELL_KEY = /^(?:(header)|(?:cell|barcode)-(\d+))-(\d+)(-lower)?$/;
const GROUP_KEY = /^group-(\d+)$/;

/**
 * 描いたセルに付いた名前（data-pl-cell）を読む。見出しは header-列、行は cell-行-列（バーコードは barcode-行-列）、
 * 下段は末尾に -lower が付く。グループの見出しは group-最初の行。明細のない表の文言（empty）は列のセルではないので undefined。
 *
 * @example parseCellKey('cell-2-0-lower') // { kind: 'cell', rowOnPage: 2, columnIndex: 0, isLower: true }
 */
export function parseCellKey(key: string): CellAddress | undefined {
  const group = GROUP_KEY.exec(key);
  if (group !== null) {
    return { kind: 'groupHeader', rowOnPage: Number(group[1]), columnIndex: 0, isLower: false };
  }
  const match = CELL_KEY.exec(key);
  if (match === null) return undefined;
  const [, header, row, column, lower] = match;
  return {
    kind: header === undefined ? 'cell' : 'header',
    rowOnPage: row === undefined ? undefined : Number(row),
    columnIndex: Number(column),
    isLower: lower !== undefined,
  };
}

/** セルの定義の場所。描画の記録（schema/render-trace.schema.json）の path と同じ形にする。 */
export function cellPathOf(tablePath: string, { kind, columnIndex, isLower }: CellAddress): string {
  if (kind === 'groupHeader') return `${tablePath}/group/header`;
  const column = `${tablePath}/columns/${columnIndex}${isLower ? '/lower' : ''}`;
  return kind === 'header' ? `${column}/header` : column;
}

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
  const type = address.kind === 'header' ? 'headerCell' : address.kind;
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
  return {
    ...common,
    content: fieldContentOf(definition, component.source, target.field),
    textStyle:
      'barcode' in target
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

/** セルの設定が書いてある場所（列・下段・グループの見出し）。 */
function targetOf(
  table: TableComponent | FixedTableComponent,
  { kind, columnIndex, isLower }: CellAddress,
) {
  if (kind === 'groupHeader') return 'group' in table ? table.group?.header : undefined;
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
