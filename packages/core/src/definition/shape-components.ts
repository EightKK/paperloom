import { z } from 'zod';
import { boxStyleShape, commonShape, placementShape } from './component-shapes.js';
import { DEFAULTS } from './defaults.js';
import {
  colorSchema,
  lengthMmSchema,
  lineMmSchema,
  lineStyleSchema,
  positiveLengthMmSchema,
} from './primitives.js';

/**
 * 線と面と空白の部品（line・rect・rule・spacer）の定義。値を持たず、帳票の形だけを描く。
 */

export const lineComponentSchema = z
  .object({
    type: z.literal('line'),
    ...commonShape,
    xMm: lengthMmSchema.describe('始点の左からの位置（mm）'),
    yMm: lengthMmSchema.describe('始点の上からの位置（mm）'),
    toXMm: lengthMmSchema.describe('終点の左からの位置（mm）'),
    toYMm: lengthMmSchema.describe('終点の上からの位置（mm）'),
    thicknessMm: lineMmSchema.optional().describe(`線の太さ（mm）。省略すると ${DEFAULTS.lineMm}`),
    color: colorSchema.optional().describe('線の色'),
    style: lineStyleSchema.optional(),
  })
  .strict()
  .describe('2点を結ぶ線。box の中にだけ置ける');

export const rectComponentSchema = z
  .object({
    type: z.literal('rect'),
    ...commonShape,
    ...placementShape,
    ...boxStyleShape,
    radiusMm: lengthMmSchema.optional().describe('角の丸み（mm）'),
  })
  .strict()
  .describe('四角形。塗りや枠に使う。box の中にだけ置ける');

export const ruleComponentSchema = z
  .object({
    type: z.literal('rule'),
    ...commonShape,
    thicknessMm: lineMmSchema.optional().describe(`線の太さ（mm）。省略すると ${DEFAULTS.lineMm}`),
    color: colorSchema.optional().describe('線の色'),
    style: lineStyleSchema.optional(),
  })
  .strict()
  .describe('横幅いっぱいの横線。stack の中にだけ置ける');

export const spacerComponentSchema = z
  .object({
    type: z.literal('spacer'),
    ...commonShape,
    heightMm: positiveLengthMmSchema.optional().describe('空ける高さ（mm）'),
    weight: placementShape.weight,
    widthMm: placementShape.widthMm,
  })
  .strict()
  .describe('空白。stack では高さ、row では幅を空ける');
