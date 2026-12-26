import { z } from 'zod';
import { commonShape, fontShape, valueTextShape } from './component-shapes.js';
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
  verticalAlignSchema,
} from './primitives.js';
import { tablePaginationShape } from './table-pagination.js';
import {
  columnBarcodeSchema,
  columnHeaderSchema,
  columnImageSchema,
  headerGroupsShape,
  LOWER_CELL_RULES,
  lowerCellShape,
  MAX_ROW_STYLES,
  MERGED_CELLS_DESCRIPTION,
  MERGED_CELL_RULES,
  mergedCellShape,
  ROW_STYLES_DESCRIPTION,
  rowStyleShape,
  tableBordersSchema,
  tableRowStyleSchema,
} from './table-shapes.js';

export {
  headerGroupSchema,
  MAX_HEADER_GROUP_TIERS,
  MAX_ROW_STYLES,
  tableRowStyleSchema,
} from './table-shapes.js';
export {
  MAX_ROW_BREAKS,
  ROW_BREAK_RULES,
  rowBreakSchema,
  tableGroupSchema,
} from './table-pagination.js';

/**
 * 一覧を行として描く表の部品（table・fixedTable）の定義。両方に共通の項目は table-shapes.ts に置く。
 */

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
    image: columnImageSchema.optional(),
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
    borders: tableBordersSchema,
    lineColor: colorSchema.optional().describe('罫線の色'),
    lineMm: lineMmSchema
      .optional()
      .describe(
        '罫線の太さ（mm）。印刷では約 0.265mm 単位に丸められる（ブラウザの表の罫線の制約）',
      ),
    ...headerGroupsShape,
    headerFill: colorSchema.optional().describe('見出し行の背景の色'),
    headerColor: colorSchema.optional().describe('見出し行の文字の色'),
    headerAlign: horizontalAlignSchema
      .optional()
      .describe(
        '列の見出しの横の揃え。省略すると、列（2段の明細の下段では lower）の align に合わせる。まとめの見出し（headerGroups）は、いつも範囲の中央に置く',
      ),
    verticalAlign: verticalAlignSchema
      .optional()
      .describe(
        `見出しと行のセルの中での、文字・バーコード・画像の縦の揃え。1ページより高く、途中で改ページする行では、上に揃える。省略すると ${DEFAULTS.verticalAlign}`,
      ),
    minRowHeightMm: positiveLengthMmSchema
      .optional()
      .describe(
        '明細の行の最低の高さ（mm）。文字が収まらない行は、これより高くなる。2段の明細では、上段と下段のそれぞれを、少なくともこの半分の高さにする。列の見出し・グループの見出し・emptyText の行には使わない',
      ),
    stripeFill: colorSchema.optional().describe('偶数行の背景の色'),
    rowStyles: z
      .array(tableRowStyleSchema)
      .min(1)
      .max(MAX_ROW_STYLES)
      .optional()
      .describe(ROW_STYLES_DESCRIPTION),
    ...tablePaginationShape,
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
    `固定行数の表の列の下段（2段の明細）。${LOWER_CELL_RULES}。各段の高さは、行は rowHeightMm、見出しは headerHeightMm を見出しの段の数で等しく分けた高さ`,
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
        '前の行と同じ表示なら空欄にする（得意先や日付の繰り返しを消す）。横に結合したセル（rowStyles の mergedCells）の範囲に入る列は、次の行で値をもう一度表示する。ページの最初の行と、左にある hideRepeated の列の値が変わった行では表示する。lower を書いた列は、上段と下段の両方が前の行と同じときに両方を空欄にする。省略すると false',
      ),
    ...valueTextShape,
    barcode: columnBarcodeSchema.optional(),
    lower: fixedTableLowerCellSchema.optional(),
  })
  .strict()
  .describe('固定行数の表の列');

export const fixedTableMergedCellSchema = z
  .object({ ...mergedCellShape, fit: cellFitSchema })
  .strict()
  .describe(`固定行数の表の、横に結合したセル。${MERGED_CELL_RULES}`);

export const fixedTableRowStyleSchema = z
  .object({
    ...rowStyleShape,
    mergedCells: z
      .array(fixedTableMergedCellSchema)
      .min(1)
      .optional()
      .describe(MERGED_CELLS_DESCRIPTION),
  })
  .strict()
  .describe('固定行数の表の行の書式。when を満たす行の背景・文字の色・太さ・結合を変える');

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
        `見出し行の高さ（mm）。0 にすると見出しを出さない。まとめの見出し（headerGroups）や下段（lower）があるときは、全部の段の高さで、段の数で等しく分ける。省略すると ${DEFAULTS.fixedTableHeaderHeightMm}`,
      ),
    fontPt: fontPtSchema
      .optional()
      .describe(`文字の大きさ（pt）。省略すると ${DEFAULTS.tableFontPt}`),
    headerFontPt: fontPtSchema.optional().describe('見出しの文字の大きさ（pt）'),
    ...headerGroupsShape,
    borders: tableBordersSchema,
    lineColor: colorSchema.optional().describe('罫線の色'),
    lineMm: lineMmSchema.optional().describe('罫線の太さ（mm）'),
    headerFill: colorSchema.optional().describe('見出し行の背景の色'),
    headerColor: colorSchema.optional().describe('見出し行の文字の色'),
    rowStyles: z
      .array(fixedTableRowStyleSchema)
      .min(1)
      .max(MAX_ROW_STYLES)
      .optional()
      .describe(ROW_STYLES_DESCRIPTION),
  })
  .strict()
  .describe(
    '固定行数の表。1ページの行数は pagination.rowsPerPage で決まり、余った行は空欄で描く。fixedRows の帳票の box の中にだけ置ける',
  );
