import { z } from 'zod';
import {
  barcodeOptionsShape,
  barcodeSymbologySchema,
  commonShape,
  placementShape,
  rotationShape,
} from './component-shapes.js';
import { colorSchema, fieldReferenceSchema } from './primitives.js';

/**
 * バーコードの部品（barcode）の定義。表の列に描くバーコードは table-shapes.ts の columnBarcodeSchema。
 */

/** moduleMm の範囲。0.05mm 未満のバーは印刷できず、5mm を超えるバーコードは帳票では使わない。 */
export const MIN_MODULE_MM = 0.05;
export const MAX_MODULE_MM = 5;

export const barcodeComponentSchema = z
  .object({
    type: z.literal('barcode'),
    ...commonShape,
    ...placementShape,
    symbology: barcodeSymbologySchema,
    text: z.string().optional().describe('固定の値。field と同時には指定できない'),
    field: fieldReferenceSchema.optional().describe('バーコードにする値の参照'),
    ...barcodeOptionsShape,
    color: colorSchema.optional().describe('バーの色'),
    moduleMm: z
      .number()
      .min(MIN_MODULE_MM)
      .max(MAX_MODULE_MM)
      .optional()
      .describe(
        '1モジュール（最も細いバー、2次元バーコードでは1つのセル）の幅（mm）。書くと枠いっぱいに引き伸ばさず、この幅で枠の中央に描く。ラベルプリンタのドットの整数倍にすると読み取りやすい（203dpi は 0.125mm、305dpi は 0.0833mm の倍数）。1次元バーコードの高さは枠に合わせる。枠に収まらないと render.barcode_invalid。japanpost には使えない',
      ),
    ...rotationShape,
  })
  .strict()
  .describe('バーコード。widthMm と heightMm が必須');
