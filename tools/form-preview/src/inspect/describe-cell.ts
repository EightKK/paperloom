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
  readonly kind: 'header' | 'cell';
  /** このページの何行目か（0 から）。見出しでは undefined。 */
  readonly rowOnPage: number | undefined;
  readonly columnIndex: number;
  /** 2段の明細の下段か。 */
  readonly isLower: boolean;
}

const CELL_KEY = /^(?:(header)|(?:cell|barcode)-(\d+))-(\d+)(-lower)?$/;

/**
 * 描いたセルに付いた名前（data-pl-cell）を読む。見出しは header-列、行は cell-行-列（バーコードは barcode-行-列）、
 * 下段は末尾に -lower が付く。明細のない表の文言（empty）は列のセルではないので undefined。
 *
 * @example parseCellKey('cell-2-0-lower') // { kind: 'cell', rowOnPage: 2, columnIndex: 0, isLower: true }
 */
export function parseCellKey(key: string): CellAddress | undefined {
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
  const column = component.columns[address.columnIndex];
  const target = address.isLower ? column?.lower : column;
  if (target === undefined) return undefined;
  const type = address.kind === 'header' ? 'headerCell' : 'cell';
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
  if (type === 'headerCell') {
    const text = resolveLabel(target.header, definition.texts ?? {});
    // 見出しの書体の太さと大きさは描画が決めるので、設定は出さず、描いた文字の大きさだけを見せる。
    return { ...common, content: { kind: 'text', text }, textStyle: undefined };
  }
  const label = listFieldLabelOf(definition.inputs, target.field, component.source);
  const fields = ownValue(definition.inputs.lists, component.source)?.fields;
  return {
    ...common,
    content: {
      kind: 'field',
      reference: target.field,
      label,
      valueType: ownValue(fields, target.field)?.type,
    },
    textStyle: 'barcode' in target ? undefined : cellTextStyleOf(table.textStyle, target),
  };
}

/** セルの文字の設定。表全体の設定に、列の揃えと収め方を重ねる。 */
function cellTextStyleOf(
  tableStyle: TextStyleSummary | undefined,
  column: { readonly align?: TextStyleSummary['align']; readonly fit?: TextFit },
): TextStyleSummary | undefined {
  if (tableStyle === undefined) return undefined;
  return {
    ...tableStyle,
    align: column.align ?? DEFAULTS.horizontalAlign,
    fit: column.fit ?? tableStyle.fit,
  };
}
