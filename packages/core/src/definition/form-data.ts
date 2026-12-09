import { z } from 'zod';

/**
 * 印字データの形。項目の中身が帳票の inputs と合っているかは validate-data.ts で確かめる。
 */

/**
 * 印字データの数の範囲。ブラウザ（JavaScript）は ±(2^53 - 1) を超える整数を正確に持てず、JSON を読んだ時点で
 * 末尾の桁が変わる（9007199254740993 が …992 になる）。Java は正確に持てるため、同じデータで表示が変わらないよう、
 * どちらでも正確に扱える範囲だけを認める。
 */
export const SAFE_NUMBER_LIMIT = Number.MAX_SAFE_INTEGER;

export const scalarValueSchema = z
  .union([
    z.string(),
    z
      .number()
      .min(-SAFE_NUMBER_LIMIT)
      .max(SAFE_NUMBER_LIMIT)
      .describe(`数値。-${SAFE_NUMBER_LIMIT}〜${SAFE_NUMBER_LIMIT}`),
    z.boolean(),
    z.null(),
  ])
  .describe('文字列・数値・真偽値・null のいずれか');

export const rowSchema = z.record(z.string(), scalarValueSchema).describe('一覧の1行');

/** 1つの一覧の行。 */
export const listRowsSchema = z.array(rowSchema);

export const formDataSchema = z
  .object({
    values: z.record(z.string(), scalarValueSchema).optional().describe('1枚に1つずつある項目の値'),
    lists: z.record(z.string(), listRowsSchema).optional().describe('一覧の行'),
  })
  .strict()
  .describe('1件の印字データ');

export type ScalarValue = z.infer<typeof scalarValueSchema>;
export type Row = z.infer<typeof rowSchema>;
export type FormData = z.infer<typeof formDataSchema>;
