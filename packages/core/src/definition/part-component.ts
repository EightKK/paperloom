import { z } from 'zod';
import { commonShape, placementShape } from './component-shapes.js';
import { DEFINITION_FILE_PATTERN, identifierSchema, MAX_VERSION } from './primitives.js';

/**
 * 共通部品（form-part.ts）を使う場所の定義。描く前に、resolveDefinition が共通部品の中身に置き換える（ADR 0017）。
 */

const partFieldReferenceSchema = z
  .string()
  .regex(
    /^(?:\$text\.)?[A-Za-z][A-Za-z0-9_]*$/,
    'inputs.values の項目名か、$text.名前 を指定してください',
  )
  .describe('共通部品の項目に渡す値。inputs.values の項目名か、$text.名前');

export const partComponentSchema = z
  .object({
    type: z.literal('part'),
    ...commonShape,
    id: identifierSchema.describe(
      '共通部品を使う場所の名前（必須）。共通部品の中の id・書式・文言の名前は、前に「この名前_」を付けて帳票に入る',
    ),
    file: z
      .string()
      .regex(
        DEFINITION_FILE_PATTERN,
        'このファイルからの相対パス（例：./parts/address-v1.json）で、上の階層をたどらない形にしてください',
      )
      .describe('共通部品のファイル。このファイルからの相対パス（例：./parts/address-v1.json）'),
    version: z
      .number()
      .int()
      .min(1)
      .max(MAX_VERSION)
      .describe('使う共通部品の版。ファイルの中の version と違うとエラーになる'),
    fields: z
      .record(identifierSchema, partFieldReferenceSchema)
      .optional()
      .describe(
        '共通部品の項目（共通部品の fields）に渡す値。キーは共通部品の項目名、値はこの帳票の inputs.values の項目名か $text.名前。共通部品のすべての項目に書く',
      ),
    ...placementShape,
  })
  .strict()
  .describe(
    '共通部品を使う場所。位置・大きさ・表示の条件はここに書き、中身は共通部品のファイルから取り込む',
  );
