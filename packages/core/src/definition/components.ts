import { z } from 'zod';
import {
  assetPathSchema,
  colorSchema,
  fieldReferenceSchema,
  fontPtSchema,
  horizontalAlignSchema,
  lengthMmSchema,
  lineMmSchema,
  lineStyleSchema,
  positiveLengthMmSchema,
  verticalAlignSchema,
} from './primitives.js';
import { DEFAULTS } from './defaults.js';
import {
  barcodeSymbologySchema,
  boxStyleShape,
  commonShape,
  fontShape,
  placementShape,
  rotationShape,
  valueTextShape,
} from './component-shapes.js';
import {
  fixedTableComponentSchema,
  tableComponentSchema,
  type fixedTableColumnSchema,
  type fixedTableLowerCellSchema,
  type rowStyleSchema,
  type tableColumnSchema,
  type tableLowerCellSchema,
} from './table-components.js';

export {
  fixedTableComponentSchema,
  MAX_ROW_STYLES,
  rowStyleSchema,
  tableComponentSchema,
} from './table-components.js';

/**
 * 帳票の本体（body）を組み立てる部品の定義。
 * すべての帳票をこの部品の組み合わせで表す（ADR 0003）。
 * 部品をどこに置けるか（box の中だけ、など）は validation/rules/placement-rule.ts で検証する。
 */

/** moduleMm の範囲。0.05mm 未満のバーは印刷できず、5mm を超えるバーコードは帳票では使わない。 */
export const MIN_MODULE_MM = 0.05;
export const MAX_MODULE_MM = 5;

/** 1文字ずつ同じ幅の枠に入れる表示（郵便番号・金額の桁枠など）。 */
export const textCellsSchema = z
  .object({
    count: z.number().int().min(1).max(40).describe('枠の数'),
    align: z
      .enum(['left', 'right'])
      .optional()
      .describe(
        `left は左の枠から、right は右の枠から詰める（金額など）。省略すると ${DEFAULTS.horizontalAlign}`,
      ),
    lineMm: lineMmSchema
      .optional()
      .describe('枠線の太さ（mm）。省略すると枠線を描かない（枠を別に描く場合）'),
    lineColor: colorSchema.optional().describe(`枠線の色。省略すると ${DEFAULTS.lineColor}`),
  })
  .strict()
  .describe(
    '1文字ずつ同じ幅の枠に入れる。郵便番号や金額の桁枠に使う。枠の幅は widthMm を count で等分し、文字は枠の中央に置く。枠より文字が多いと render.text_overflow になる。fit は使わない',
  );

export const textComponentSchema = z
  .object({
    type: z.literal('text'),
    ...commonShape,
    ...placementShape,
    ...valueTextShape,
    ...fontShape,
    text: z.string().optional().describe('固定の文言。field と同時には指定できない'),
    field: fieldReferenceSchema
      .optional()
      .describe('差し込む値の参照。text と同時には指定できない'),
    fontPt: fontPtSchema.optional().describe(`文字の大きさ（pt）。省略すると ${DEFAULTS.fontPt}`),
    minFontPt: fontPtSchema
      .optional()
      .describe(
        `fit が shrink・wrapShrink のときの下限（pt）。省略すると ${DEFAULTS.shrinkMinFontPt}`,
      ),
    bold: z.boolean().optional().describe('太字にするか'),
    align: horizontalAlignSchema.optional(),
    verticalAlign: verticalAlignSchema.optional(),
    lineHeight: z
      .number()
      .min(0.8)
      .max(3)
      .optional()
      .describe('行の高さ（文字の大きさに対する倍率）'),
    color: colorSchema.optional().describe('文字の色'),
    backgroundColor: colorSchema.optional().describe('背景の色'),
    cells: textCellsSchema.optional(),
    fit: z
      .enum(['wrap', 'clip', 'shrink', 'wrapShrink'])
      .optional()
      .describe(
        `枠に収まらないときの扱い。wrap は折り返してはみ出しを診断で知らせる、clip は1行で切る、shrink は1行のまま縮小する、wrapShrink は折り返しても収まらないときに minFontPt まで縮小する（住所・品名など長さの違う文）。省略すると ${DEFAULTS.textFit}`,
      ),
    writingMode: z
      .enum(['horizontal', 'vertical'])
      .optional()
      .describe(
        `書く向き。vertical は縦書きで、行は右から左へ並ぶ。縦書きでは align が行の中の上下の揃え（left は上、right は下）、verticalAlign が行の並びの左右の揃え（top は右、bottom は左）になる。widthMm・heightMm が必要で、cells は使えない。省略すると ${DEFAULTS.writingMode}`,
      ),
    textOrientation: z
      .enum(['mixed', 'upright'])
      .optional()
      .describe(
        `縦書きでの英数字の向き。mixed は英数字を横に倒す、upright はすべての文字を立てる（住所の番地など）。省略すると ${DEFAULTS.textOrientation}`,
      ),
    ...rotationShape,
  })
  .strict()
  .describe('文字。固定の文言か、差し込む値を表示する');

export const lineComponentSchema = z
  .object({
    type: z.literal('line'),
    ...commonShape,
    xMm: lengthMmSchema.describe('始点の左からの位置（mm）'),
    yMm: lengthMmSchema.describe('始点の上からの位置（mm）'),
    toXMm: lengthMmSchema.describe('終点の左からの位置（mm）'),
    toYMm: lengthMmSchema.describe('終点の上からの位置（mm）'),
    thicknessMm: lineMmSchema.optional().describe(`線の太さ（mm）。省略すると ${DEFAULTS.lineMm}`),
    color: colorSchema.optional().describe('線の色'),
    style: lineStyleSchema.optional(),
  })
  .strict()
  .describe('2点を結ぶ線。box の中にだけ置ける');

export const rectComponentSchema = z
  .object({
    type: z.literal('rect'),
    ...commonShape,
    ...placementShape,
    ...boxStyleShape,
    radiusMm: lengthMmSchema.optional().describe('角の丸み（mm）'),
  })
  .strict()
  .describe('四角形。塗りや枠に使う。box の中にだけ置ける');

export const ruleComponentSchema = z
  .object({
    type: z.literal('rule'),
    ...commonShape,
    thicknessMm: lineMmSchema.optional().describe(`線の太さ（mm）。省略すると ${DEFAULTS.lineMm}`),
    color: colorSchema.optional().describe('線の色'),
    style: lineStyleSchema.optional(),
  })
  .strict()
  .describe('横幅いっぱいの横線。stack の中にだけ置ける');

export const spacerComponentSchema = z
  .object({
    type: z.literal('spacer'),
    ...commonShape,
    heightMm: positiveLengthMmSchema.optional().describe('空ける高さ（mm）'),
    weight: placementShape.weight,
    widthMm: placementShape.widthMm,
  })
  .strict()
  .describe('空白。stack では高さ、row では幅を空ける');

export const imageComponentSchema = z
  .object({
    type: z.literal('image'),
    ...commonShape,
    ...placementShape,
    src: assetPathSchema
      .optional()
      .describe(
        '画像の相対パス（png・jpg・webp・svg）。帳票定義に決めた画像を描く。field と同時には指定できない',
      ),
    field: fieldReferenceSchema
      .optional()
      .describe(
        '画像の相対パスを持つ値の参照（inputs.values の項目名）。印字データの値で画像を選ぶ（写真・署名・図面など）。値は src と同じ形でなければならず、空なら描かない。src と同時には指定できない',
      ),
    fit: z
      .enum(['contain', 'cover'])
      .optional()
      .describe(
        `枠への収め方。contain は全体を収める、cover は枠を埋める。省略すると ${DEFAULTS.imageFit}`,
      ),
    alt: z.string().optional().describe('画像の説明'),
    ...rotationShape,
  })
  .strict()
  .describe(
    '画像。src（帳票定義の画像）か field（印字データの値で選ぶ画像）のどちらか1つと、widthMm・heightMm が必須',
  );

export const barcodeComponentSchema = z
  .object({
    type: z.literal('barcode'),
    ...commonShape,
    ...placementShape,
    symbology: barcodeSymbologySchema,
    text: z.string().optional().describe('固定の値。field と同時には指定できない'),
    field: fieldReferenceSchema.optional().describe('バーコードにする値の参照'),
    showText: z.boolean().optional().describe('1次元バーコードの下に値を文字で表示するか'),
    textFontPt: fontPtSchema
      .optional()
      .describe(`showText の文字の大きさ（pt）。省略すると ${DEFAULTS.barcodeTextFontPt}`),
    errorCorrection: z
      .enum(['L', 'M', 'Q', 'H'])
      .optional()
      .describe(`QRコードの誤り訂正レベル。省略すると ${DEFAULTS.qrErrorCorrection}`),
    color: colorSchema.optional().describe('バーの色'),
    moduleMm: z
      .number()
      .min(MIN_MODULE_MM)
      .max(MAX_MODULE_MM)
      .optional()
      .describe(
        '1モジュール（最も細いバー、2次元バーコードでは1つのセル）の幅（mm）。書くと枠いっぱいに引き伸ばさず、この幅で枠の中央に描く。ラベルプリンタのドットの整数倍にすると読み取りやすい（203dpi は 0.125mm、305dpi は 0.0833mm の倍数）。1次元バーコードの高さは枠に合わせる。枠に収まらないと render.barcode_invalid。japanpost には使えない',
      ),
    ...rotationShape,
  })
  .strict()
  .describe('バーコード。widthMm と heightMm が必須');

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

export const componentSchema: z.ZodType<Component> = z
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
  ])
  .meta({ id: 'PaperloomComponent', description: '帳票の部品' });

export type ComponentType = Component['type'];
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
export type RowStyle = z.infer<typeof rowStyleSchema>;

/** 子の部品を持つ部品。 */
export type ContainerComponent = BoxComponent | StackComponent | RowComponent;

/** 子の部品を持つかどうかを判定する。 */
export function isContainerComponent(component: Component): component is ContainerComponent {
  return component.type === 'box' || component.type === 'stack' || component.type === 'row';
}
