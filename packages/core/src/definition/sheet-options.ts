import { z } from 'zod';
import { conditionSchema } from './condition.js';
import { DEFAULTS } from './defaults.js';
import { fontSchema } from './fonts.js';
import {
  assetPathSchema,
  colorSchema,
  fieldReferenceSchema,
  fontPtSchema,
  identifierSchema,
} from './primitives.js';

/**
 * 用紙全体にかかわる設定：下地（background）・透かし（watermark）・部数（copies）。
 * 重ね刷り（印刷済みの用紙に刷る）と複写式の伝票（正・控など）のために使う。
 */

/** 部数の上限。複写式の伝票は多くても5〜6枚なので、誤りを早めに見つけるために抑える。 */
export const MAX_COPIES = 10;

export const backgroundSchema = z
  .object({
    src: assetPathSchema.describe(
      '下地の画像の相対パス。用紙全体（余白を含む）に引き伸ばして描く。様式の PDF は SVG に変換して使う',
    ),
    print: z
      .boolean()
      .optional()
      .describe(
        `false にすると、画面での確認にだけ使い、印刷しない（印刷済みの用紙に刷るときの位置合わせ用）。省略すると ${DEFAULTS.backgroundPrint}`,
      ),
    opacity: z
      .number()
      .min(0.05)
      .max(1)
      .optional()
      .describe(`下地の濃さ（0.05〜1）。省略すると ${DEFAULTS.backgroundOpacity}`),
  })
  .strict()
  .describe(
    '用紙の下地。様式をスキャンした画像や、様式の線を描いた SVG を敷き、その上に値を刷る。paper.marginMm を 0 にした帳票でだけ使え、flow の帳票では使えない',
  );

export const watermarkSchema = z
  .object({
    text: z.string().min(1).optional().describe('透かしの文言。field と同時には指定できない'),
    field: fieldReferenceSchema
      .optional()
      .describe('透かしにする値の参照（例：$copy.label）。text と同時には指定できない'),
    when: conditionSchema.optional().describe('透かしを描く条件。満たさないときは描かない'),
    font: fontSchema.optional().describe('透かしの書体。省略すると帳票全体の書体'),
    fontPt: fontPtSchema
      .optional()
      .describe(`文字の大きさ（pt）。省略すると ${DEFAULTS.watermarkFontPt}`),
    bold: z.boolean().optional().describe(`太字にするか。省略すると ${DEFAULTS.watermarkBold}`),
    color: colorSchema.optional().describe(`文字の色。省略すると ${DEFAULTS.watermarkColor}`),
    opacity: z
      .number()
      .min(0.05)
      .max(1)
      .optional()
      .describe(`文字の濃さ（0.05〜1）。省略すると ${DEFAULTS.watermarkOpacity}`),
    angleDeg: z
      .number()
      .min(-90)
      .max(90)
      .optional()
      .describe(`文字の傾き（度）。正の値で右上がり。省略すると ${DEFAULTS.watermarkAngleDeg}`),
  })
  .strict()
  .describe(
    '透かし。「再発行」「控」などの文言を、本体（ラベル用紙では1面）の中央に、内容の上へ薄く重ねる。flow の帳票では使えない',
  );

export const copySchema = z
  .object({
    id: identifierSchema.describe('部の名前。when で $copy.id と比べるのに使う'),
    label: z.string().min(1).describe('部の表示名（例：納品書（控））。$copy.label で参照する'),
  })
  .strict()
  .describe('複写式の1部');

export const copiesSchema = z
  .array(copySchema)
  .min(2)
  .max(MAX_COPIES)
  .describe(
    `複写式の部数。1件の印字データを、ここに並べた部の数だけ続けて描く（2〜${MAX_COPIES}部）。部ごとの違いは $copy.label・$copy.id・$copy.number・$copy.count と when で表す`,
  );

export type Background = z.infer<typeof backgroundSchema>;
export type Watermark = z.infer<typeof watermarkSchema>;
export type Copy = z.infer<typeof copySchema>;
