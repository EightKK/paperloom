import {
  DEFAULTS,
  resolveLabel,
  type Component,
  type ComponentType,
  type FieldType,
  type FormDefinition,
} from '@paperloom/core';
import { valueAtPointer } from './json-pointer.js';
import { TYPE_LABELS, type CELL_TYPE_LABELS } from './labels.js';
import { listFieldLabelOf, referenceLabelOf } from './reference-label.js';
import { textStyleOf, type TextFit, type TextStyleSummary } from './text-style-summary.js';

/**
 * 帳票定義の部品1つを、プレビューで見せる情報（何を・どの書体で・どう収めるか）にまとめる。
 * 描画した要素の data-pl-path から、この情報を引く。
 */

/** 部品が表示するもの。 */
export type ContentSummary =
  | {
      readonly kind: 'field';
      readonly reference: string;
      readonly label: string;
      readonly valueType: FieldType | undefined;
    }
  | { readonly kind: 'text'; readonly text: string }
  | { readonly kind: 'image'; readonly src: string }
  | { readonly kind: 'none' };

export interface ColumnSummary {
  readonly header: string;
  readonly field: string;
  readonly label: string;
  /** 列の幅。fixedTable は mm、table は比率。 */
  readonly width: string;
  /** fixedTable の列の幅（mm）。table の列は比率で決まるので undefined。 */
  readonly widthMm: number | undefined;
  /**
   * fixedTable の列の（上段の）セルの高さ（mm）。行の高さで、下段（lower）のある列はその半分
   * （描画の決まりの写し：packages/vue/src/layout/fixed-table-layout.ts の tierBoxesOf）。
   * table の行の高さは文字で決まるので undefined。
   */
  readonly cellHeightMm: number | undefined;
  readonly fit: TextFit;
  /** バーコードの列の規格。 */
  readonly barcode: string | undefined;
  /** 値で選ぶ画像を描く列か（table だけ）。 */
  readonly isImage: boolean;
}

export interface ComponentSummary {
  readonly path: string;
  /** 部品の種類。表のセル（describe-cell.ts）では cell・headerCell・groupHeader。 */
  readonly type: ComponentType | keyof typeof CELL_TYPE_LABELS;
  /** 表のセルで、表の部品の場所。ほかでは undefined。 */
  readonly tablePath: string | undefined;
  readonly typeLabel: string;
  readonly id: string | undefined;
  readonly description: string | undefined;
  readonly content: ContentSummary;
  /** 文字を描く部品（text・table・fixedTable）の文字の設定。 */
  readonly textStyle: TextStyleSummary | undefined;
  /** 帳票定義に書いた位置と大きさ（mm）。書いていない項目は含まない。 */
  readonly geometry: Readonly<Partial<Record<GeometryKey, number>>>;
  readonly columns: readonly ColumnSummary[];
  /** 子の部品を除いた、部品の定義そのもの。 */
  readonly json: Readonly<Record<string, unknown>>;
}

/** 帳票定義に書く位置と大きさの項目。部品の詳しい情報に、この順で出す。 */
export const GEOMETRY_KEYS = ['xMm', 'yMm', 'widthMm', 'heightMm', 'weight'] as const;
export type GeometryKey = (typeof GEOMETRY_KEYS)[number];

/** path の部品を説明する。部品でない場所（表の列など）なら undefined。 */
export function describeComponent(
  definition: FormDefinition,
  path: string,
): ComponentSummary | undefined {
  const value = valueAtPointer(definition, path);
  if (!isComponent(value)) {
    return undefined;
  }
  // 入れ物の子の部品は、それぞれの枠で見せるので、部品の定義の表示からは除く。
  const json = Object.fromEntries(Object.entries(value).filter(([key]) => key !== 'children'));
  return {
    path,
    tablePath: undefined,
    type: value.type,
    typeLabel: TYPE_LABELS[value.type],
    id: value.id,
    description: value.description,
    content: contentOf(value, definition),
    textStyle: textStyleOf(value, definition),
    geometry: geometryOf(json),
    columns: columnsOf(value, definition),
    json,
  };
}

function isComponent(value: unknown): value is Component {
  if (typeof value !== 'object' || value === null || !('type' in value)) return false;
  return typeof value.type === 'string' && Object.hasOwn(TYPE_LABELS, value.type);
}

function contentOf(component: Component, definition: FormDefinition): ContentSummary {
  if (component.type === 'image' && component.src !== undefined) {
    return { kind: 'image', src: component.src };
  }
  if (component.type !== 'text' && component.type !== 'barcode' && component.type !== 'image') {
    return { kind: 'none' };
  }
  // 印字データの値で選ぶ画像（image の field）は、差し込む値と同じく項目名で表す。
  if (component.type !== 'image' && component.text !== undefined) {
    return { kind: 'text', text: component.text };
  }
  if (component.field === undefined) {
    return { kind: 'none' };
  }
  return {
    kind: 'field',
    reference: component.field,
    ...referenceLabelOf(component.field, definition),
  };
}

function geometryOf(json: Readonly<Record<string, unknown>>): Partial<Record<GeometryKey, number>> {
  return Object.fromEntries(
    GEOMETRY_KEYS.flatMap((key) => (typeof json[key] === 'number' ? [[key, json[key]]] : [])),
  );
}

function columnsOf(component: Component, definition: FormDefinition): ColumnSummary[] {
  if (component.type !== 'table' && component.type !== 'fixedTable') {
    return [];
  }
  const texts = definition.texts ?? {};
  // 幅を mm で書く列は fixedTable の列。table の列は比率で幅を決め、セルはいつも折り返す。
  return component.columns.map((column) => ({
    header: resolveLabel(column.header, texts),
    field: column.field,
    label: listFieldLabelOf(definition.inputs, column.field, component.source),
    width: 'widthMm' in column ? `${column.widthMm}mm` : `比率 ${column.weight}`,
    widthMm: 'widthMm' in column ? column.widthMm : undefined,
    cellHeightMm:
      component.type === 'fixedTable'
        ? component.rowHeightMm / (column.lower === undefined ? 1 : 2)
        : undefined,
    fit: 'widthMm' in column ? (column.fit ?? DEFAULTS.fixedTableCellFit) : 'wrap',
    barcode: column.barcode?.symbology,
    isImage: 'image' in column && column.image !== undefined,
  }));
}
