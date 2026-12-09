import { z } from 'zod';
import { DEFAULTS } from './defaults.js';
import { fontSchema } from './fonts.js';
import { componentSchema } from './components.js';
import { inputsSchema } from './inputs.js';
import { paginationSchema } from './pagination.js';
import {
  identifierSchema,
  lengthMmSchema,
  MAX_VERSION,
  positiveLengthMmSchema,
} from './primitives.js';
import { valueFormatSchema } from './value-format.js';
import { backgroundSchema, copiesSchema, watermarkSchema } from './sheet-options.js';

/**
 * 帳票定義の形式の版。互換性を壊す変更をしたときだけ上げる（開発標準 6章）。
 */
export const FORMAT_VERSION = 1;

/** 用紙の最小寸法。これより小さいラベルは想定しない。 */
const MIN_PAPER_MM = 10;

export const paperSchema = z
  .object({
    widthMm: positiveLengthMmSchema.min(MIN_PAPER_MM).describe('用紙の幅（mm）'),
    heightMm: positiveLengthMmSchema.min(MIN_PAPER_MM).describe('用紙の高さ（mm）'),
    marginMm: lengthMmSchema.describe('上下左右の余白（mm）。ラベルは 0 にすることが多い'),
  })
  .strict()
  .describe('用紙');

/**
 * 帳票定義と派生定義（form-variant.ts）に共通する、帳票を名指す項目。
 */
export const definitionHeaderShape = {
  $schema: z.string().optional().describe('エディタ用の JSON Schema の場所。描画には使わない'),
  formatVersion: z.literal(FORMAT_VERSION).describe('帳票定義の形式の版'),
  id: identifierSchema.describe('帳票の識別子。版をまたいで同じにする'),
  version: z
    .number()
    .int()
    .min(1)
    .max(MAX_VERSION)
    .describe('帳票の版。公開した版は変更せず、修正は新しい版にする'),
  title: z.string().min(1).describe('帳票の名前'),
  description: z.string().optional().describe('人やAIのための説明'),
};

/**
 * 帳票定義と派生定義に共通する、見せ方の設定。
 */
export const presentationShape = {
  font: fontSchema
    .optional()
    .describe(
      `帳票全体の書体。省略するとアプリの既定（通常は ${DEFAULTS.font}）。部品ごとの font で変えられる`,
    ),
  formats: z
    .record(identifierSchema, valueFormatSchema)
    .optional()
    .describe(
      '名前を付けた書式。部品の format に名前を書いて参照する。ここを変えるだけで、帳票全体の日付や数値の見せ方を変えられる',
    ),
  texts: z
    .record(identifierSchema, z.string())
    .optional()
    .describe(
      '名前を付けた文言。部品の field に $text.名前 と書いて参照する。敬称や項目名など、帳票ごとに変えたい文言を1か所にまとめる',
    ),
};

export const formDefinitionSchema = z
  .object({
    ...definitionHeaderShape,
    paper: paperSchema,
    pagination: paginationSchema,
    inputs: inputsSchema,
    ...presentationShape,
    background: backgroundSchema.optional(),
    watermark: watermarkSchema.optional(),
    copies: copiesSchema.optional(),
    body: componentSchema.describe('帳票の本体'),
  })
  .strict()
  .describe('帳票定義');

export type Paper = z.infer<typeof paperSchema>;
export type FormDefinition = z.infer<typeof formDefinitionSchema>;
