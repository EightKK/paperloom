import { z } from 'zod';
import { fieldReferenceSchema } from './primitives.js';

/**
 * 部品を表示する条件（when）。値の比較を1つ書くか、all・any・not で条件を組み合わせる。
 * 式の文字列は使わず、JSON の形だけで書く（開発標準 6章：定義はデータであり、コードではない）。
 */

const scalarSchema = z.union([z.string(), z.number(), z.boolean(), z.null()]);
const orderedSchema = z.union([z.number(), z.string()]);

/** 値を比べる演算。field と一緒に、どれか1つだけを書く。 */
export const CONDITION_OPERATORS = [
  'equals',
  'notEquals',
  'in',
  'notIn',
  'isEmpty',
  'greaterThan',
  'greaterOrEqual',
  'lessThan',
  'lessOrEqual',
] as const;

/** 条件を組み合わせる書き方。どれか1つだけを書き、field と演算は書かない。 */
export const CONDITION_GROUPS = ['all', 'any', 'not'] as const;

type Scalar = string | number | boolean | null;

export interface Condition {
  field?: string | undefined;
  equals?: Scalar | undefined;
  notEquals?: Scalar | undefined;
  in?: Scalar[] | undefined;
  notIn?: Scalar[] | undefined;
  isEmpty?: boolean | undefined;
  greaterThan?: number | string | undefined;
  greaterOrEqual?: number | string | undefined;
  lessThan?: number | string | undefined;
  lessOrEqual?: number | string | undefined;
  all?: Condition[] | undefined;
  any?: Condition[] | undefined;
  not?: Condition | undefined;
}

export const conditionSchema: z.ZodType<Condition> = z
  .object({
    field: fieldReferenceSchema.optional().describe('比べる値の参照（text の field と同じ書き方）'),
    equals: scalarSchema
      .optional()
      .describe('値がこれと等しい（文字として比べる。1 と "1" は等しい）'),
    notEquals: scalarSchema.optional().describe('値がこれと等しくない'),
    in: z.array(scalarSchema).min(1).optional().describe('値がこの中のどれかと等しい'),
    notIn: z.array(scalarSchema).min(1).optional().describe('値がこの中のどれとも等しくない'),
    isEmpty: z
      .boolean()
      .optional()
      .describe('true なら値が空（未入力・空文字）、false なら値がある'),
    greaterThan: orderedSchema
      .optional()
      .describe('値がこれより大きい。数値は数として、日付（YYYY-MM-DD）は文字として比べる'),
    greaterOrEqual: orderedSchema.optional().describe('値がこれ以上'),
    lessThan: orderedSchema.optional().describe('値がこれより小さい'),
    lessOrEqual: orderedSchema.optional().describe('値がこれ以下'),
    get all() {
      return z.array(conditionSchema).min(1).optional().describe('すべての条件を満たす');
    },
    get any() {
      return z.array(conditionSchema).min(1).optional().describe('どれかの条件を満たす');
    },
    get not() {
      return conditionSchema.optional().describe('条件を満たさない');
    },
  })
  .strict()
  .describe(
    '表示する条件。{ "field": "参照", 演算: 値 } を1つ書くか、all・any・not で組み合わせる。例：{ "field": "coolType", "equals": "chilled" }',
  )
  // describe は新しいスキーマを返すので、id は最後に付ける（入れ子の参照が同じ id になるように）。
  .meta({ id: 'PaperloomCondition' });
