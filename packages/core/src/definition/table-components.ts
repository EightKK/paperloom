import { z } from 'zod';
import {
  barcodeSymbologySchema,
  commonShape,
  fontShape,
  valueTextShape,
} from './component-shapes.js';
import { conditionSchema } from './condition.js';
import { DEFAULTS } from './defaults.js';
import {
  colorSchema,
  fieldReferenceSchema,
  fontPtSchema,
  horizontalAlignSchema,
  identifierSchema,
  lengthMmSchema,
  lineMmSchema,
  positiveLengthMmSchema,
} from './primitives.js';

/**
 * 一覧を行として描く表の部品（table・fixedTable）の定義。
 */

const columnHeaderSchema = z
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
    showText: z.boolean().optional().describe('1次元バーコードの下に値を文字で表示するか'),
    textFontPt: fontPtSchema
      .optional()
      .describe(`showText の文字の大きさ（pt）。省略すると ${DEFAULTS.barcodeTextFontPt}`),
    errorCorrection: z
      .enum(['L', 'M', 'Q', 'H'])
      .optional()
      .describe(`QRコードの誤り訂正レベル。省略すると ${DEFAULTS.qrErrorCorrection}`),
  })
  .strict()
  .describe(
    '列の値を、文字の代わりにバーコードで描く。値には format だけを当てる（prefix・suffix は付けない）。値が空の行には描かない',
  );

/** 1つの表に書ける行の書式の上限。条件の数がこれを超える表は、データの側で行の種類をまとめる。 */
export const MAX_ROW_STYLES = 20;

/** 行の値で変える、行の書式（背景・文字の色・太さ）。 */
export const rowStyleSchema = z
  .object({
    when: conditionSchema.describe(
      'この書式を使う条件。field には一覧の行の項目名だけを書く（$ で始まる参照は使えない）',
    ),
    fill: colorSchema
      .optional()
      .describe('行の背景の色。列の backgroundColor と stripeFill より優先する'),
    color: colorSchema.optional().describe('行の文字の色。列の color より優先する'),
    bold: z.boolean().optional().describe('行の文字を太字にするか'),
  })
  .strict()
  .describe('行の書式。when を満たす行の背景・文字の色・太さを変える');

/** table と fixedTable に共通の、行の書式の一覧。 */
const rowStylesShape = {
  rowStyles: z
    .array(rowStyleSchema)
    .min(1)
    .max(MAX_ROW_STYLES)
    .optional()
    .describe(
      '行の値による行の書式。上から順に条件を確かめ、最初に満たしたものだけを使う（例：状態が作業中の行を黄色に、変換の側で入れた小計の行を太字に）',
    ),
};

/**
 * 列の下段（2段の明細）に書ける項目。table と fixedTable に共通。
 * 幅・色・背景は列のものを使い、バーコードと hideRepeated は上段（列そのもの）にだけ書ける。
 * 下段ごとに変えたい形が出てきたら、ここに項目を足す（項目の追加は互換性を保つ変更）。
 */
const lowerCellShape = {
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
const LOWER_CELL_RULES =
  'lower を書いた列は上下2段に分かれ、列の header・field などを上段に、lower を下段に描く。表の中に lower を書いた列が1つでもあると、lower のない列は上下2段をつないだ1つのセルになる';

export const tableLowerCellSchema = z
  .object(lowerCellShape)
  .strict()
  .describe(
    `表の列の下段（2段の明細）。${LOWER_CELL_RULES}。各段の高さは、その段の中でいちばん高いセルに合わせる。文字の色と背景の色は列のものを使う`,
  );

export const tableColumnSchema = z
  .object({
    header: columnHeaderSchema,
    field: fieldReferenceSchema.describe('一覧の行の項目名'),
    weight: z.number().gt(0).max(1000).describe('列の幅の比率'),
    align: horizontalAlignSchema.optional(),
    color: colorSchema.optional().describe('文字の色'),
    backgroundColor: colorSchema.optional().describe('背景の色'),
    ...valueTextShape,
    barcode: columnBarcodeSchema.optional(),
    lower: tableLowerCellSchema.optional(),
  })
  .strict()
  .describe('表の列');

export const tableComponentSchema = z
  .object({
    type: z.literal('table'),
    ...commonShape,
    ...fontShape,
    source: identifierSchema.describe('行として繰り返す一覧の名前（inputs.lists のキー）'),
    columns: z.array(tableColumnSchema).min(1).describe('列の定義。左から順に並ぶ'),
    fontPt: fontPtSchema
      .optional()
      .describe(`文字の大きさ（pt）。省略すると ${DEFAULTS.tableFontPt}`),
    headerFontPt: fontPtSchema.optional().describe('見出しの文字の大きさ（pt）'),
    cellPaddingMm: lengthMmSchema
      .optional()
      .describe(`セルの内側の余白（mm）。省略すると ${DEFAULTS.tableCellPaddingMm}`),
    borders: z
      .enum(['all', 'horizontal', 'outer', 'none'])
      .optional()
      .describe(`罫線の引き方。省略すると ${DEFAULTS.tableBorders}`),
    lineColor: colorSchema.optional().describe('罫線の色'),
    lineMm: lineMmSchema
      .optional()
      .describe(
        '罫線の太さ（mm）。印刷では約 0.265mm 単位に丸められる（ブラウザの表の罫線の制約）',
      ),
    headerFill: colorSchema.optional().describe('見出し行の背景の色'),
    headerColor: colorSchema.optional().describe('見出し行の文字の色'),
    stripeFill: colorSchema.optional().describe('偶数行の背景の色'),
    ...rowStylesShape,
    emptyText: z.string().optional().describe('行がないときに表示する文言'),
  })
  .strict()
  .describe('流し込み型の表。ページをまたぐと見出しを繰り返す。stack の中にだけ置ける');

/** 固定行数の表のセルに、文字が収まらないときの扱い。 */
const cellFitSchema = z
  .enum(['clip', 'shrink', 'wrapShrink'])
  .optional()
  .describe(
    `セルに収まらないときの扱い。clip は1行で切る、shrink は1行のまま縮小する、wrapShrink は折り返しても収まらないときに縮小する（下限は ${DEFAULTS.shrinkMinFontPt}pt）。省略すると ${DEFAULTS.fixedTableCellFit}`,
  );

export const fixedTableLowerCellSchema = z
  .object({ ...lowerCellShape, fit: cellFitSchema })
  .strict()
  .describe(
    `固定行数の表の列の下段（2段の明細）。${LOWER_CELL_RULES}。各段の高さは、行は rowHeightMm、見出しは headerHeightMm の半分`,
  );

export const fixedTableColumnSchema = z
  .object({
    header: columnHeaderSchema,
    field: fieldReferenceSchema.describe('一覧の行の項目名'),
    widthMm: positiveLengthMmSchema.describe('列の幅（mm）'),
    align: horizontalAlignSchema.optional(),
    fit: cellFitSchema,
    hideRepeated: z
      .boolean()
      .optional()
      .describe(
        '前の行と同じ表示なら空欄にする（得意先や日付の繰り返しを消す）。ページの最初の行と、左にある hideRepeated の列の値が変わった行では表示する。lower を書いた列は、上段と下段の両方が前の行と同じときに両方を空欄にする。省略すると false',
      ),
    ...valueTextShape,
    barcode: columnBarcodeSchema.optional(),
    lower: fixedTableLowerCellSchema.optional(),
  })
  .strict()
  .describe('固定行数の表の列');

export const fixedTableComponentSchema = z
  .object({
    type: z.literal('fixedTable'),
    ...commonShape,
    xMm: lengthMmSchema.describe('左端の位置（mm）'),
    yMm: lengthMmSchema.describe('上端の位置（mm）'),
    ...fontShape,
    source: identifierSchema.describe('行として使う一覧の名前。pagination.list と同じにする'),
    columns: z.array(fixedTableColumnSchema).min(1).describe('列の定義。左から順に並ぶ'),
    rowHeightMm: positiveLengthMmSchema.describe('1行の高さ（mm）'),
    headerHeightMm: lengthMmSchema
      .optional()
      .describe(
        `見出し行の高さ（mm）。0 にすると見出しを出さない。省略すると ${DEFAULTS.fixedTableHeaderHeightMm}`,
      ),
    fontPt: fontPtSchema
      .optional()
      .describe(`文字の大きさ（pt）。省略すると ${DEFAULTS.tableFontPt}`),
    headerFontPt: fontPtSchema.optional().describe('見出しの文字の大きさ（pt）'),
    borders: z
      .enum(['all', 'horizontal', 'outer', 'none'])
      .optional()
      .describe(`罫線の引き方。省略すると ${DEFAULTS.tableBorders}`),
    lineColor: colorSchema.optional().describe('罫線の色'),
    lineMm: lineMmSchema.optional().describe('罫線の太さ（mm）'),
    headerFill: colorSchema.optional().describe('見出し行の背景の色'),
    headerColor: colorSchema.optional().describe('見出し行の文字の色'),
    ...rowStylesShape,
  })
  .strict()
  .describe(
    '固定行数の表。1ページの行数は pagination.rowsPerPage で決まり、余った行は空欄で描く。fixedRows の帳票の box の中にだけ置ける',
  );
