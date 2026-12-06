import {
  DEFAULTS,
  FONTS,
  resolveLabel,
  type Component,
  type ComponentType,
  type FieldType,
  type FixedTableComponent,
  type FontKey,
  type FormDefinition,
  type TableComponent,
} from '@paperloom/core';
import { valueAtPointer } from './json-pointer.js';
import { listFieldLabelOf, referenceLabelOf } from './reference-label.js';

/**
 * 帳票定義の部品1つを、プレビューで見せる情報（何を・どの書体で・どう収めるか）にまとめる。
 * 描画した要素の data-pl-path から、この情報を引く。
 */

export const TYPE_LABELS: Readonly<Record<ComponentType, string>> = {
  box: '座標の領域',
  stack: '縦並び',
  row: '横並び',
  text: '文字',
  line: '線',
  rect: '四角形',
  rule: '横線',
  spacer: '空白',
  image: '画像',
  barcode: 'バーコード',
  table: '表',
  fixedTable: '固定行数の表',
};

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

export interface TextStyleSummary {
  readonly font: FontKey;
  /** 部品か帳票定義で書体を指定したか。指定がなければアプリの既定（ゴシック）になる。 */
  readonly isFontSpecified: boolean;
  readonly fontPt: number;
  readonly bold: boolean;
  readonly fit: 'wrap' | 'shrink' | 'clip' | 'wrapShrink';
  readonly minFontPt: number;
  readonly align: string;
  readonly lineHeight: number;
  readonly isVertical: boolean;
}

export interface ColumnSummary {
  readonly header: string;
  readonly field: string;
  readonly label: string;
  /** 列の幅。fixedTable は mm、table は比率。 */
  readonly width: string;
  readonly fit: 'wrap' | 'shrink' | 'clip' | 'wrapShrink';
  readonly barcode: string | undefined;
}

export interface ComponentSummary {
  readonly path: string;
  readonly type: ComponentType;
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

const GEOMETRY_KEYS = ['xMm', 'yMm', 'widthMm', 'heightMm', 'weight'] as const;
type GeometryKey = (typeof GEOMETRY_KEYS)[number];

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

function textStyleOf(
  component: Component,
  definition: FormDefinition,
): TextStyleSummary | undefined {
  // 書体を省略したときは、アプリの既定（PaperloomDocument の fontFamily。ゴシック）になる。
  if (component.type === 'text') {
    const fontPt = component.fontPt ?? DEFAULTS.fontPt;
    return {
      ...fontOf(component.font, definition),
      fontPt,
      bold: component.bold === true,
      fit: component.fit ?? DEFAULTS.textFit,
      // 描画（core の findFittingSize）と同じく、下限が文字の大きさを超えるときは文字の大きさで止める。
      minFontPt: Math.min(component.minFontPt ?? DEFAULTS.shrinkMinFontPt, fontPt),
      align: component.align ?? DEFAULTS.horizontalAlign,
      lineHeight: component.lineHeight ?? DEFAULTS.lineHeight,
      isVertical: component.writingMode === 'vertical',
    };
  }
  if (component.type === 'table' || component.type === 'fixedTable') {
    return tableStyleOf(component, definition);
  }
  return undefined;
}

/** 表全体の文字の設定。列ごとの収め方は columns に出す。 */
function tableStyleOf(
  component: TableComponent | FixedTableComponent,
  definition: FormDefinition,
): TextStyleSummary {
  const fontPt = component.fontPt ?? DEFAULTS.tableFontPt;
  return {
    ...fontOf(component.font, definition),
    fontPt,
    bold: false,
    // table は折り返し、fixedTable は列ごとに縮小か切り取り（既定は縮小）。
    fit: component.type === 'fixedTable' ? 'shrink' : 'wrap',
    minFontPt: Math.min(DEFAULTS.shrinkMinFontPt, fontPt),
    align: 'left',
    lineHeight: DEFAULTS.lineHeight,
    isVertical: false,
  };
}

function fontOf(
  font: FontKey | undefined,
  definition: FormDefinition,
): Pick<TextStyleSummary, 'font' | 'isFontSpecified'> {
  const specified = font ?? definition.font;
  return { font: specified ?? DEFAULTS.font, isFontSpecified: specified !== undefined };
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
  return component.columns.map((column) => ({
    header: resolveLabel(column.header, texts),
    field: column.field,
    label: listFieldLabelOf(definition.inputs, column.field, component.source),
    width: 'widthMm' in column ? `${column.widthMm}mm` : `比率 ${column.weight}`,
    fit: 'widthMm' in column ? (column.fit ?? DEFAULTS.fixedTableCellFit) : 'wrap',
    barcode: column.barcode?.symbology,
  }));
}

/** 書体の表示名（BIZ UDGothic など）。 */
export function fontNameOf(font: FontKey): string {
  return FONTS[font].family;
}
