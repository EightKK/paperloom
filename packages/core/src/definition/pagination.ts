import { z } from 'zod';
import { DEFAULTS } from './defaults.js';
import {
  colorSchema,
  fontPtSchema,
  identifierSchema,
  lengthMmSchema,
  positiveLengthMmSchema,
} from './primitives.js';

/** 1ページの行数の上限。これを超える帳票は flow で作る。 */
export const MAX_ROWS_PER_PAGE = 200;

export const pageNumberSchema = z
  .object({
    position: z
      .enum(['top-left', 'top-center', 'top-right', 'bottom-left', 'bottom-center', 'bottom-right'])
      .describe('ページ番号を出す余白の位置'),
    format: z
      .enum(['current', 'current-total'])
      .optional()
      .describe(
        `current は「1」、current-total は「1 / 3」。省略すると ${DEFAULTS.pageNumberFormat}`,
      ),
    fontPt: fontPtSchema
      .optional()
      .describe(`文字の大きさ（pt）。省略すると ${DEFAULTS.pageNumberFontPt}`),
    color: colorSchema.optional().describe('文字の色'),
  })
  .strict()
  .describe('ページ番号。用紙の余白に表示するので、marginMm に余裕が必要');

export const singlePaginationSchema = z
  .object({
    mode: z.literal('single'),
  })
  .strict()
  .describe('1件の印字データを1ページに描く。ラベルや1枚ものの伝票に使う。body は box');

export const flowPaginationSchema = z
  .object({
    mode: z.literal('flow'),
    pageNumber: pageNumberSchema.optional(),
  })
  .strict()
  .describe('内容を上から流し込み、改ページはブラウザに任せる。一覧表などに使う');

export const fixedRowsPaginationSchema = z
  .object({
    mode: z.literal('fixedRows'),
    list: identifierSchema.describe('ページに分ける一覧の名前（inputs.lists のキー）'),
    rowsPerPage: z.number().int().min(1).max(MAX_ROWS_PER_PAGE).describe('1ページの行数'),
  })
  .strict()
  .describe(
    '一覧を決まった行数ごとにページに分け、各ページを同じ様式で描く。頁計・繰越が必要な伝票に使う。body は box',
  );

export const labelSheetPaginationSchema = z
  .object({
    mode: z.literal('labelSheet'),
    columns: z.number().int().min(1).max(20).describe('横に並ぶラベルの数'),
    rows: z.number().int().min(1).max(50).describe('縦に並ぶラベルの数'),
    labelWidthMm: positiveLengthMmSchema.describe('ラベル1枚の幅（mm）'),
    labelHeightMm: positiveLengthMmSchema.describe('ラベル1枚の高さ（mm）'),
    pitchXMm: positiveLengthMmSchema
      .optional()
      .describe(
        '左のラベルの左端から、右隣のラベルの左端までの距離（mm）。省略すると labelWidthMm（すき間なし）',
      ),
    pitchYMm: positiveLengthMmSchema
      .optional()
      .describe('上のラベルの上端から、下のラベルの上端までの距離（mm）。省略すると labelHeightMm'),
    offsetXMm: lengthMmSchema
      .optional()
      .describe(
        `描ける領域（用紙の余白の内側）の左端から、最初のラベルの左端までの距離（mm）。省略すると ${DEFAULTS.labelOffsetMm}`,
      ),
    offsetYMm: lengthMmSchema
      .optional()
      .describe(
        `描ける領域の上端から、最初のラベルの上端までの距離（mm）。省略すると ${DEFAULTS.labelOffsetMm}`,
      ),
    order: z
      .enum(['across', 'down'])
      .optional()
      .describe(
        `並べる順。across は左から右へ並べて次の行へ、down は上から下へ並べて次の列へ。省略すると ${DEFAULTS.labelOrder}`,
      ),
  })
  .strict()
  .describe(
    'ラベル用紙（A4 12面など）に、1件の印字データを1枚のラベルとして並べる。body は box で、大きさはラベル1枚分。用紙の余白（marginMm）を 0 にし、offsetXMm・offsetYMm で用紙の端から最初のラベルまでの距離を書くとよい。使いかけの用紙は、アプリが PaperloomDocument の label-skip で飛ばす枚数を渡す',
  );

export const paginationSchema = z
  .discriminatedUnion('mode', [
    singlePaginationSchema,
    flowPaginationSchema,
    fixedRowsPaginationSchema,
    labelSheetPaginationSchema,
  ])
  .describe('ページの分け方');

export type PageNumber = z.infer<typeof pageNumberSchema>;
export type LabelSheetPagination = z.infer<typeof labelSheetPaginationSchema>;
export type Pagination = z.infer<typeof paginationSchema>;
export type PaginationMode = Pagination['mode'];

/**
 * 1ページの行数。決まった行数でページを分けるのは fixedRows の帳票だけで、それ以外は 0 にする
 * （fixedTable は fixedRows の帳票にだけ置けるので、ほかの帳票では表の高さを見出し行だけで求める）。
 *
 * @example rowsPerPageOf({ mode: 'fixedRows', list: 'lines', rowsPerPage: 10 }) // 10
 * @example rowsPerPageOf({ mode: 'single' }) // 0
 */
export function rowsPerPageOf(pagination: Pagination): number {
  return pagination.mode === 'fixedRows' ? pagination.rowsPerPage : 0;
}
