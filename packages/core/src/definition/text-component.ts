import { z } from 'zod';
import {
  commonShape,
  fontShape,
  placementShape,
  rotationShape,
  valueTextShape,
} from './component-shapes.js';
import { DEFAULTS } from './defaults.js';
import {
  colorSchema,
  fieldReferenceSchema,
  fontPtSchema,
  horizontalAlignSchema,
  lineMmSchema,
  verticalAlignSchema,
} from './primitives.js';

/**
 * 文字の部品（text）の定義。固定の文言か差し込む値を、折り返し・縮小・縦書き・桁枠で描く。
 */

/** 1文字ずつ同じ幅の枠に入れる表示（郵便番号・金額の桁枠など）。 */
export const textCellsSchema = z
  .object({
    count: z.number().int().min(1).max(40).describe('枠の数'),
    align: z
      .enum(['left', 'right'])
      .optional()
      .describe(
        `left は左の枠から、right は右の枠から詰める（金額など）。省略すると ${DEFAULTS.horizontalAlign}`,
      ),
    lineMm: lineMmSchema
      .optional()
      .describe('枠線の太さ（mm）。省略すると枠線を描かない（枠を別に描く場合）'),
    lineColor: colorSchema.optional().describe(`枠線の色。省略すると ${DEFAULTS.lineColor}`),
  })
  .strict()
  .describe(
    '1文字ずつ同じ幅の枠に入れる。郵便番号や金額の桁枠に使う。枠の幅は widthMm を count で等分し、文字は枠の中央に置く。枠より文字が多いと render.text_overflow になる。fit は使わない',
  );

export const textComponentSchema = z
  .object({
    type: z.literal('text'),
    ...commonShape,
    ...placementShape,
    ...valueTextShape,
    ...fontShape,
    text: z.string().optional().describe('固定の文言。field と同時には指定できない'),
    field: fieldReferenceSchema
      .optional()
      .describe('差し込む値の参照。text と同時には指定できない'),
    fontPt: fontPtSchema.optional().describe(`文字の大きさ（pt）。省略すると ${DEFAULTS.fontPt}`),
    minFontPt: fontPtSchema
      .optional()
      .describe(
        `fit が shrink・wrapShrink のときの下限（pt）。省略すると ${DEFAULTS.shrinkMinFontPt}`,
      ),
    bold: z.boolean().optional().describe('太字にするか'),
    align: horizontalAlignSchema.optional(),
    verticalAlign: verticalAlignSchema.optional(),
    lineHeight: z
      .number()
      .min(0.8)
      .max(3)
      .optional()
      .describe('行の高さ（文字の大きさに対する倍率）'),
    color: colorSchema.optional().describe('文字の色'),
    backgroundColor: colorSchema.optional().describe('背景の色'),
    cells: textCellsSchema.optional(),
    fit: z
      .enum(['wrap', 'clip', 'shrink', 'wrapShrink'])
      .optional()
      .describe(
        `枠に収まらないときの扱い。wrap は折り返してはみ出しを診断で知らせる、clip は1行で切る、shrink は1行のまま縮小する、wrapShrink は折り返しても収まらないときに minFontPt まで縮小する（住所・品名など長さの違う文）。省略すると ${DEFAULTS.textFit}`,
      ),
    writingMode: z
      .enum(['horizontal', 'vertical'])
      .optional()
      .describe(
        `書く向き。vertical は縦書きで、行は右から左へ並ぶ。縦書きでは align が行の中の上下の揃え（left は上、right は下）、verticalAlign が行の並びの左右の揃え（top は右、bottom は左）になる。widthMm・heightMm が必要で、cells は使えない。省略すると ${DEFAULTS.writingMode}`,
      ),
    textOrientation: z
      .enum(['mixed', 'upright'])
      .optional()
      .describe(
        `縦書きでの英数字の向き。mixed は英数字を横に倒す、upright はすべての文字を立てる（住所の番地など）。省略すると ${DEFAULTS.textOrientation}`,
      ),
    ...rotationShape,
  })
  .strict()
  .describe('文字。固定の文言か、差し込む値を表示する');
