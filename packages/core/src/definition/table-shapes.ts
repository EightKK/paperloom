import { z } from 'zod';
import {
  barcodeOptionsShape,
  barcodeSymbologySchema,
  imageFitSchema,
  valueTextShape,
} from './component-shapes.js';
import { conditionSchema } from './condition.js';
import { DEFAULTS } from './defaults.js';
import {
  colorSchema,
  fieldReferenceSchema,
  horizontalAlignSchema,
  positiveLengthMmSchema,
} from './primitives.js';

/**
 * 一覧を行として描く表の部品（table・fixedTable）で共通に使う項目の組とスキーマ。
 * 表の部品そのものは table-components.ts で定義する。
 */

export const columnHeaderSchema = z
  .string()
  .describe(
    '列の見出し。$text.名前 と書くと、帳票定義の texts の文言を使う（派生定義で言語を変えるとき）',
  );

/** 列の値を、文字の代わりにバーコードで描く指定。 */
export const columnBarcodeSchema = z
  .object({
    symbology: barcodeSymbologySchema,
    heightMm: positiveLengthMmSchema
      .optional()
      .describe(
        `バーコードの高さ（mm）。table で使い、省略すると ${DEFAULTS.tableBarcodeHeightMm}。fixedTable では行の高さに合わせる`,
      ),
    ...barcodeOptionsShape,
  })
  .strict()
  .describe(
    '列の値を、文字の代わりにバーコードで描く。値には format だけを当てる（prefix・suffix は付けない）。値が空の行には描かない',
  );

/** 列の値で選ぶ画像を、文字の代わりに描く指定。table の列にだけ書ける。 */
export const columnImageSchema = z
  .object({
    heightMm: positiveLengthMmSchema
      .optional()
      .describe(
        `画像の高さ（mm）。省略すると ${DEFAULTS.tableImageHeightMm}。幅は、列の幅からセルの内側の余白を除いた幅`,
      ),
    fit: imageFitSchema.optional(),
  })
  .strict()
  .describe(
    '列の値で選ぶ画像を、文字の代わりに描く。値は画像の相対パスで、image 部品の field と同じ形。format・prefix・suffix・emptyText は使わない。値が空の行には描かず、高さも取らない。barcode と同時には指定できない',
  );

/** 罫線の引き方。table と fixedTable で共通。 */
export const tableBordersSchema = z
  .enum(['all', 'horizontal', 'outer', 'none'])
  .optional()
  .describe(`罫線の引き方。省略すると ${DEFAULTS.tableBorders}`);

/** まとめの見出しを重ねられる段数の上限（列の見出しの段は数えない）。 */
export const MAX_HEADER_GROUP_TIERS = 2;

/** 列の範囲。列の番号は、左から 1、2、3… と数える。 */
const columnNumberSchema = z.number().int().min(1);
const columnRangeShape = {
  fromColumn: columnNumberSchema.describe('範囲の最初の列の番号（左から 1、2、3… と数える）'),
  toColumn: columnNumberSchema.describe('範囲の最後の列の番号。この列も範囲に含む'),
};

export const headerGroupSchema = z
  .object({ ...columnRangeShape, header: columnHeaderSchema })
  .strict()
  .describe('まとめの見出し。続いた列の見出しの上に、1つの見出しを付ける');

/** table と fixedTable に共通の、まとめの見出し。 */
export const headerGroupsShape = {
  headerGroups: z
    .array(z.array(headerGroupSchema).min(1))
    .min(1)
    .max(MAX_HEADER_GROUP_TIERS)
    .optional()
    .describe(
      `まとめの見出し（多段見出し）。上の段から順に、段ごとの見出しの一覧を書く（${MAX_HEADER_GROUP_TIERS} 段まで）。どの見出しにも入らない列は、上の段から列の見出しまでをつないだ1つのセルになる。下の段の見出しは、上の段の1つの見出しの範囲に収めるか、上の段の見出しがない列だけに付ける`,
    ),
};

/** 行の書式で、続いた列を1つのセルにする指定。table と fixedTable に共通の項目。 */
export const mergedCellShape = {
  ...columnRangeShape,
  field: fieldReferenceSchema.describe('結合したセルに描く、一覧の行の項目名'),
  align: horizontalAlignSchema.optional(),
  ...valueTextShape,
};

export const MERGED_CELL_RULES =
  '2列以上の続いた列を1つのセルにする。範囲の列の値・バーコード・画像・下段は描かない。文字と背景の色は、行の書式になければ範囲の最初の列のものを使う。2段の明細では、上下2段をつないだセルになる';

export const tableMergedCellSchema = z
  .object(mergedCellShape)
  .strict()
  .describe(`横に結合したセル。${MERGED_CELL_RULES}`);

/** 1つの表に書ける行の書式の上限。条件の数がこれを超える表は、データの側で行の種類をまとめる。 */
export const MAX_ROW_STYLES = 20;

/** 行の値で変える、行の書式のうち、table と fixedTable に共通の項目。 */
export const rowStyleShape = {
  when: conditionSchema.describe(
    'この書式を使う条件。field には一覧の行の項目名だけを書く（$ で始まる参照は使えない）',
  ),
  fill: colorSchema
    .optional()
    .describe('行の背景の色。列の backgroundColor と stripeFill より優先する'),
  color: colorSchema.optional().describe('行の文字の色。列の color より優先する'),
  bold: z.boolean().optional().describe('行の文字を太字にするか'),
};

export const MERGED_CELLS_DESCRIPTION =
  '横に結合するセル。左から順でなくてもよいが、範囲は重ねられない（例：小計の行で「得意先計」を3列分の幅に描く）';

export const tableRowStyleSchema = z
  .object({
    ...rowStyleShape,
    mergedCells: z
      .array(tableMergedCellSchema)
      .min(1)
      .optional()
      .describe(MERGED_CELLS_DESCRIPTION),
    minHeightMm: positiveLengthMmSchema
      .optional()
      .describe('行の最低の高さ（mm）。表の minRowHeightMm の代わりに使う'),
  })
  .strict()
  .describe('行の書式。when を満たす行の背景・文字の色・太さ・結合・最低の高さを変える');

export const ROW_STYLES_DESCRIPTION =
  '行の値による行の書式。上から順に条件を確かめ、最初に満たしたものだけを使う（例：状態が作業中の行を黄色に、変換の側で入れた小計の行を太字に）';

/**
 * 列の下段（2段の明細）に書ける項目。table と fixedTable に共通。
 * 幅・色・背景は列のものを使い、バーコード・画像と hideRepeated は上段（列そのもの）にだけ書ける。
 * 下段ごとに変えたい形が出てきたら、ここに項目を足す（項目の追加は互換性を保つ変更）。
 */
export const lowerCellShape = {
  header: z
    .string()
    .describe(
      '下段の見出し。$text.名前 と書くと、帳票定義の texts の文言を使う（派生定義で言語を変えるとき）',
    ),
  field: fieldReferenceSchema.describe('下段に描く、一覧の行の項目名'),
  align: horizontalAlignSchema.optional(),
  ...valueTextShape,
};

/** lower のない列が上下2段をつないだ1つのセルになることと、hideRepeated との関係。両方の表に共通の説明。 */
export const LOWER_CELL_RULES =
  'lower を書いた列は上下2段に分かれ、列の header・field などを上段に、lower を下段に描く。表の中に lower を書いた列が1つでもあると、lower のない列は上下2段をつないだ1つのセルになる';
