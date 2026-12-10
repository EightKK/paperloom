import { z } from 'zod';
import { conditionSchema } from './condition.js';
import { identifierSchema } from './primitives.js';

/**
 * 帳票が受け取る印字データの仕様（データを渡す側との約束事）。
 * 定義の中の参照はこの仕様にある項目だけを使える。
 */

/** 文字の項目の文字数の上限の上限。帳票の1項目で、これより長い文字は扱わない。 */
export const MAX_FIELD_LENGTH = 10000;

/**
 * 一覧の行の数の上限（maxRows）の上限。試験データの生成（npm run sample-data）はこの行数を作るので、
 * ブラウザで描いて印刷できる量にとどめる。Java の int（約21億）にも収まる。
 */
export const MAX_LIST_ROWS = 10000;

/** どの型の項目にもある項目。 */
const fieldSpecShape = {
  label: z.string().optional().describe('項目の日本語名'),
  required: z.boolean().optional().describe('必須の項目か。省略すると false'),
  description: z.string().optional().describe('人やAIのための説明'),
};

const stringFieldSpecSchema = z
  .object({
    type: z.literal('string'),
    ...fieldSpecShape,
    maxLength: z
      .number()
      .int()
      .min(1)
      .max(MAX_FIELD_LENGTH)
      .optional()
      .describe(
        '文字数の上限（コードポイントで数える）。超える値は data.too_long。試験データの生成（npm run sample-data）は、この長さの文字を作る',
      ),
  })
  .strict();

const numberFieldSpecSchema = z
  .object({
    type: z.literal('number'),
    ...fieldSpecShape,
    min: z
      .number()
      .optional()
      .describe('値の下限。下回る値は data.out_of_range。max と両方書くときは max 以下にする'),
    max: z
      .number()
      .optional()
      .describe('値の上限。超える値は data.out_of_range。試験データの生成は、この値を使う'),
  })
  .strict();

const dateFieldSpecSchema = z
  .object({
    type: z.literal('date'),
    ...fieldSpecShape,
  })
  .strict();

const datetimeFieldSpecSchema = z
  .object({
    type: z.literal('datetime'),
    ...fieldSpecShape,
  })
  .strict();

const timeFieldSpecSchema = z
  .object({
    type: z.literal('time'),
    ...fieldSpecShape,
  })
  .strict();

export const fieldSpecSchema = z
  .discriminatedUnion('type', [
    stringFieldSpecSchema,
    numberFieldSpecSchema,
    dateFieldSpecSchema,
    datetimeFieldSpecSchema,
    timeFieldSpecSchema,
  ])
  .describe(
    '項目の仕様。type は string・number・date（YYYY-MM-DD の文字列）・datetime（YYYY-MM-DDTHH:mm か YYYY-MM-DDTHH:mm:ss の文字列。時差は付けない）・time（HH:mm か HH:mm:ss の文字列）。文字は maxLength、数値は min・max で上限・下限を書ける',
  );

export const listSpecSchema = z
  .object({
    label: z.string().optional().describe('一覧の日本語名'),
    description: z.string().optional().describe('人やAIのための説明'),
    fields: z.record(identifierSchema, fieldSpecSchema).describe('1行が持つ項目'),
    maxRows: z
      .number()
      .int()
      .min(1)
      .max(MAX_LIST_ROWS)
      .optional()
      .describe(
        `行の数の上限（${MAX_LIST_ROWS} まで）。超える一覧は data.too_many_rows。試験データの生成は、この行数を作る`,
      ),
    detailWhen: conditionSchema
      .optional()
      .describe(
        '明細の行の条件。field には行の項目名を書く。書くと、満たす行だけを合計（$list.一覧名.sum・$page.sum・$page.carriedSum）と件数（$list.一覧名.count）に数える。変換の側で小計・見出しの行を一覧に入れるときに使う。表にはすべての行を描く',
      ),
  })
  .strict()
  .describe('明細などの一覧の仕様');

export const inputsSchema = z
  .object({
    values: z
      .record(identifierSchema, fieldSpecSchema)
      .optional()
      .describe('1枚の帳票に1つずつある項目'),
    lists: z
      .record(identifierSchema, listSpecSchema)
      .optional()
      .describe('明細などの一覧。キーが一覧の名前'),
  })
  .strict()
  .describe('印字データの仕様');

export type FieldSpec = z.infer<typeof fieldSpecSchema>;
export type ListSpec = z.infer<typeof listSpecSchema>;
export type Inputs = z.infer<typeof inputsSchema>;
export type FieldType = FieldSpec['type'];
