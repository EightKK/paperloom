import { z } from 'zod';
import { lengthMmSchema } from './primitives.js';
import { DEFAULTS } from './defaults.js';
import { commonShape, placementShape, boxStyleShape } from './component-shapes.js';
import { barcodeComponentSchema } from './barcode-component.js';
import { imageComponentSchema } from './image-component.js';
import {
  lineComponentSchema,
  rectComponentSchema,
  ruleComponentSchema,
  spacerComponentSchema,
} from './shape-components.js';
import {
  fixedTableComponentSchema,
  tableComponentSchema,
  type fixedTableColumnSchema,
  type fixedTableLowerCellSchema,
  type rowBreakSchema,
  type fixedTableRowStyleSchema,
  type headerGroupSchema,
  type tableRowStyleSchema,
  type tableColumnSchema,
  type tableGroupSchema,
  type tableLowerCellSchema,
} from './table-components.js';
import { partComponentSchema } from './part-component.js';
import { textComponentSchema } from './text-component.js';

export { barcodeComponentSchema, MAX_MODULE_MM, MIN_MODULE_MM } from './barcode-component.js';
export { imageComponentSchema } from './image-component.js';
export {
  lineComponentSchema,
  rectComponentSchema,
  ruleComponentSchema,
  spacerComponentSchema,
} from './shape-components.js';
export {
  fixedTableComponentSchema,
  MAX_ROW_BREAKS,
  MAX_ROW_STYLES,
  ROW_BREAK_RULES,
  headerGroupSchema,
  MAX_HEADER_GROUP_TIERS,
  tableComponentSchema,
} from './table-components.js';
export { textCellsSchema, textComponentSchema } from './text-component.js';
export { partComponentSchema } from './part-component.js';

/**
 * 帳票の本体（body）を組み立てる部品の定義。
 * すべての帳票をこの部品の組み合わせで表す（ADR 0003）。
 * 子を持たない部品のスキーマは種類ごとのファイル（text-component.ts・shape-components.ts・image-component.ts・
 * barcode-component.ts・table-components.ts）に置き、ここで子を持つ部品（box・stack・row）とまとめて
 * componentSchema にする。部品をどこに置けるか（box の中だけ、など）は validation/rules/placement-rule.ts で検証する。
 */

/*
 * 子の部品を持つ部品（box・stack・row）は、型が自分自身を参照する。
 * TypeScript が型を推論できるように、子を除いた部分をスキーマで定義し、
 * 子を含む型（Component）は推論した型から組み立てる。形の定義は引き続きスキーマだけにある。
 */

const boxBaseSchema = z
  .object({
    type: z.literal('box'),
    ...commonShape,
    ...placementShape,
    ...boxStyleShape,
  })
  .strict();

const stackBaseSchema = z
  .object({
    type: z.literal('stack'),
    ...commonShape,
    ...placementShape,
    gapMm: lengthMmSchema.optional().describe('部品の間の間隔（mm）'),
  })
  .strict();

const rowBaseSchema = z
  .object({
    type: z.literal('row'),
    ...commonShape,
    ...placementShape,
    gapMm: lengthMmSchema.optional().describe('部品の間の間隔（mm）'),
    verticalAlign: z
      .enum(['top', 'middle', 'bottom', 'stretch'])
      .optional()
      .describe(`子の縦方向の揃え。省略すると ${DEFAULTS.verticalAlign}`),
  })
  .strict();

type LeafComponent =
  | z.infer<typeof textComponentSchema>
  | z.infer<typeof lineComponentSchema>
  | z.infer<typeof rectComponentSchema>
  | z.infer<typeof ruleComponentSchema>
  | z.infer<typeof spacerComponentSchema>
  | z.infer<typeof imageComponentSchema>
  | z.infer<typeof barcodeComponentSchema>
  | z.infer<typeof tableComponentSchema>
  | z.infer<typeof fixedTableComponentSchema>;

export type BoxComponent = z.infer<typeof boxBaseSchema> & { children: Component[] };
export type StackComponent = z.infer<typeof stackBaseSchema> & { children: Component[] };
export type RowComponent = z.infer<typeof rowBaseSchema> & { children: Component[] };
export type Component = LeafComponent | BoxComponent | StackComponent | RowComponent;

/** 子の部品の一覧。getter にすると、定義の順序に関係なく componentSchema を参照できる。 */
function childrenOf(description: string): z.ZodArray<z.ZodType<Component>> {
  return z.array(componentSchema).describe(description);
}

export const boxComponentSchema = boxBaseSchema
  .extend({
    get children() {
      return childrenOf('中に置く部品。すべて xMm・yMm で位置を指定する');
    },
  })
  .meta({
    id: 'PaperloomBox',
    description: '座標で部品を配置する領域。ラベル全体や伝票の枠に使う',
  });

export const stackComponentSchema = stackBaseSchema
  .extend({
    get children() {
      return childrenOf('上から順に並べる部品');
    },
  })
  .meta({ id: 'PaperloomStack', description: '部品を上から順に並べる領域' });

export const rowComponentSchema = rowBaseSchema
  .extend({
    get children() {
      return childrenOf('左から順に並べる部品。幅は widthMm か weight で決める');
    },
  })
  .meta({
    id: 'PaperloomRow',
    description:
      '部品を左から順に並べる領域。流し込み型の帳票では、row の途中で改ページしない（1ページより高いときを除く）',
  });

/**
 * 部品の形。共通部品を使う場所（part）も書けるが、型（Component）には含めない。part は resolveDefinition が共通部品の中身に
 * 置き換え、置き換えていない定義は validateDefinition がエラー（part.unresolved）にするので、検証を通った帳票定義には残らない。
 * 型に含めると、描画のすべての場所で、起こらない part の扱いを書くことになる。
 */
const anyComponentSchema = z
  .discriminatedUnion('type', [
    boxComponentSchema,
    stackComponentSchema,
    rowComponentSchema,
    textComponentSchema,
    lineComponentSchema,
    rectComponentSchema,
    ruleComponentSchema,
    spacerComponentSchema,
    imageComponentSchema,
    barcodeComponentSchema,
    tableComponentSchema,
    fixedTableComponentSchema,
    partComponentSchema,
  ])
  .meta({ id: 'PaperloomComponent', description: '帳票の部品' });

export const componentSchema = anyComponentSchema as unknown as z.ZodType<Component>;

export type ComponentType = Component['type'];

const PROPERTIES_BY_TYPE = new Map<string, ReadonlySet<string>>(
  anyComponentSchema.options.map(({ shape }) => [shape.type.value, new Set(Object.keys(shape))]),
);

/**
 * 部品の種類ごとの、書ける項目の名前。
 *
 * @example componentPropertiesOf('image').has('src') // true
 */
export function componentPropertiesOf(type: ComponentType): ReadonlySet<string> {
  return PROPERTIES_BY_TYPE.get(type) ?? new Set();
}
export type PartComponent = z.infer<typeof partComponentSchema>;
export type TextComponent = z.infer<typeof textComponentSchema>;
export type LineComponent = z.infer<typeof lineComponentSchema>;
export type RectComponent = z.infer<typeof rectComponentSchema>;
export type RuleComponent = z.infer<typeof ruleComponentSchema>;
export type SpacerComponent = z.infer<typeof spacerComponentSchema>;
export type ImageComponent = z.infer<typeof imageComponentSchema>;
export type BarcodeComponent = z.infer<typeof barcodeComponentSchema>;
export type TableComponent = z.infer<typeof tableComponentSchema>;
export type TableColumn = z.infer<typeof tableColumnSchema>;
export type TableLowerCell = z.infer<typeof tableLowerCellSchema>;
export type FixedTableComponent = z.infer<typeof fixedTableComponentSchema>;
export type FixedTableColumn = z.infer<typeof fixedTableColumnSchema>;
export type FixedTableLowerCell = z.infer<typeof fixedTableLowerCellSchema>;
export type HeaderGroup = z.infer<typeof headerGroupSchema>;
/** 流し込み型の表の行の書式。 */
export type TableRowStyle = z.infer<typeof tableRowStyleSchema>;
/** 固定行数の表の行の書式。 */
export type FixedTableRowStyle = z.infer<typeof fixedTableRowStyleSchema>;
/** 表（table・fixedTable）の行の書式。 */
export type RowStyle = TableRowStyle | FixedTableRowStyle;
export type TableMergedCell = NonNullable<TableRowStyle['mergedCells']>[number];
export type FixedTableMergedCell = NonNullable<FixedTableRowStyle['mergedCells']>[number];
export type RowBreak = z.infer<typeof rowBreakSchema>;
export type TableGroup = z.infer<typeof tableGroupSchema>;

/** 子の部品を持つ部品。 */
export type ContainerComponent = BoxComponent | StackComponent | RowComponent;

/** 子の部品を持つかどうかを判定する。 */
export function isContainerComponent(component: Component): component is ContainerComponent {
  return component.type === 'box' || component.type === 'stack' || component.type === 'row';
}
