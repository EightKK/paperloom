import { z } from 'zod';
import { componentSchema } from './components.js';
import { definitionHeaderShape, presentationShape } from './form-definition.js';
import { identifierSchema } from './primitives.js';
import { isJsonObject } from './unknown-value.js';

/**
 * 共通部品：住所欄や自社の情報のように、複数の帳票で使う部品のまとまり。帳票定義とは別のファイルに置き、
 * 帳票からは部品の part（part-component.ts）で、ファイルと版を指定して使う（ADR 0017）。
 */

const partFieldSchema = z
  .object({
    type: z
      .enum(['string', 'number', 'date', 'datetime', 'time'])
      .describe('値の種類。渡す帳票の項目（inputs.values）と同じ種類にする'),
    label: z.string().optional().describe('項目の日本語名'),
    description: z.string().optional().describe('人やAIのための説明'),
  })
  .strict()
  .describe('共通部品が受け取る値の仕様');

export const formPartSchema = z
  .object({
    ...definitionHeaderShape,
    kind: z.literal('part').describe('共通部品のファイルであることを示す'),
    id: identifierSchema.describe('共通部品の識別子。版をまたいで同じにする'),
    version: definitionHeaderShape.version.describe(
      '共通部品の版。使っている帳票がある版は変更せず、修正は新しいファイルと版にする',
    ),
    title: z.string().min(1).describe('共通部品の名前'),
    fields: z
      .record(identifierSchema, partFieldSchema)
      .optional()
      .describe('使う帳票から受け取る項目。中の部品の field には、この名前を書く'),
    formats: presentationShape.formats.describe('共通部品の中で使う、名前を付けた書式'),
    texts: presentationShape.texts.describe('共通部品の中で使う、名前を付けた文言'),
    body: componentSchema.describe(
      '共通部品の中身。box・stack・row のどれか。id・xMm・yMm・weight・when は、使う場所に書くのでここには書けない。表（table・fixedTable）は置けない',
    ),
  })
  .strict()
  .describe('共通部品。複数の帳票で使う部品のまとまり');

export type FormPart = z.infer<typeof formPartSchema>;

/** JSON を読み込んだだけの値が、共通部品として書かれているか（kind が part か）。 */
export function isPartInput(input: unknown): boolean {
  return isJsonObject(input) && input['kind'] === 'part';
}
