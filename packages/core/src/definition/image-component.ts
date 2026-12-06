import { z } from 'zod';
import { commonShape, placementShape, rotationShape } from './component-shapes.js';
import { DEFAULTS } from './defaults.js';
import { assetPathSchema, fieldReferenceSchema } from './primitives.js';

/**
 * 画像の部品（image）の定義。帳票定義に決めた画像か、印字データの値で選ぶ画像を描く。
 */

export const imageComponentSchema = z
  .object({
    type: z.literal('image'),
    ...commonShape,
    ...placementShape,
    src: assetPathSchema
      .optional()
      .describe(
        '画像の相対パス（png・jpg・webp・svg）。帳票定義に決めた画像を描く。field と同時には指定できない',
      ),
    field: fieldReferenceSchema
      .optional()
      .describe(
        '画像の相対パスを持つ値の参照（inputs.values の項目名）。印字データの値で画像を選ぶ（写真・署名・図面など）。値は src と同じ形でなければならず、空なら描かない。src と同時には指定できない',
      ),
    fit: z
      .enum(['contain', 'cover'])
      .optional()
      .describe(
        `枠への収め方。contain は全体を収める、cover は枠を埋める。省略すると ${DEFAULTS.imageFit}`,
      ),
    alt: z.string().optional().describe('画像の説明'),
    ...rotationShape,
  })
  .strict()
  .describe(
    '画像。src（帳票定義の画像）か field（印字データの値で選ぶ画像）のどちらか1つと、widthMm・heightMm が必須',
  );
