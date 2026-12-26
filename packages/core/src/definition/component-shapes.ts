import { z } from 'zod';
import { DEFAULTS } from './defaults.js';
import {
  colorSchema,
  fontPtSchema,
  identifierSchema,
  lengthMmSchema,
  lineMmSchema,
  positiveLengthMmSchema,
} from './primitives.js';
import { conditionSchema } from './condition.js';
import { fontSchema } from './fonts.js';
import { formatSpecSchema } from './value-format.js';

/**
 * 部品の定義（components.ts と、種類ごとの text-component.ts・table-components.ts など）で共通に使う項目の組。
 */

/** すべての部品が持つ項目。 */
export const commonShape = {
  id: identifierSchema
    .optional()
    .describe('診断結果やレビューで部品を指すための名前。帳票の中で重複できない'),
  description: z.string().optional().describe('人やAIのための説明。描画には使わない'),
  when: conditionSchema
    .optional()
    .describe(
      '表示する条件。満たさないときは描かない。stack・row の中では、その部品の場所も詰める',
    ),
};

/** 置き場所によって意味が変わる、位置と大きさの項目。 */
export const placementShape = {
  xMm: lengthMmSchema.optional().describe('box の中での左端の位置（mm）。box の中に置くときは必須'),
  yMm: lengthMmSchema.optional().describe('box の中での上端の位置（mm）。box の中に置くときは必須'),
  widthMm: positiveLengthMmSchema.optional().describe('幅（mm）'),
  heightMm: positiveLengthMmSchema.optional().describe('高さ（mm）'),
  weight: z
    .number()
    .gt(0)
    .max(1000)
    .optional()
    .describe('row の中での幅の比率。widthMm を指定しない子に使う'),
};

/** 値を文字にするときの項目。text と表の列で共通。 */
export const valueTextShape = {
  format: formatSpecSchema.optional(),
  prefix: z.string().optional().describe('値の前に付ける文言'),
  suffix: z.string().optional().describe('値の後に付ける文言。例：" 個"'),
  emptyText: z.string().optional().describe('値が空のときに表示する文言。省略すると何も表示しない'),
};

/** バーコードの種類。barcode 部品と表の列で共通。 */
export const barcodeSymbologySchema = z
  .enum([
    'qrcode',
    'datamatrix',
    'gs1-datamatrix',
    'pdf417',
    'code128',
    'gs1-128',
    'code39',
    'codabar',
    'ean13',
    'ean8',
    'upca',
    'itf14',
    'japanpost',
  ])
  .describe(
    'バーコードの種類。ean13 は JAN コード（標準）、ean8 は JAN コード（短縮）にも使う。codabar は NW-7 で、値の前後にスタート・ストップ文字（A〜D）を付ける（例：A123456A）。itf14 は段ボールの集合包装用（13桁か14桁）。gs1-datamatrix は gs1-128 と同じく (01)04912345678904 の形で書く。japanpost は郵便のカスタマバーコードで、郵便番号7桁と住所表示番号（例：1050011-3-2-1）',
  );

/**
 * バーコードの値の文字と誤り訂正。barcode 部品と表の列のバーコード（columnBarcodeSchema）で共通。
 * どちらも symbology の後ろの同じ並びに置く（生成する JSON Schema の項目の順が変わらないように）。
 */
export const barcodeOptionsShape = {
  showText: z.boolean().optional().describe('1次元バーコードの下に値を文字で表示するか'),
  textFontPt: fontPtSchema
    .optional()
    .describe(`showText の文字の大きさ（pt）。省略すると ${DEFAULTS.barcodeTextFontPt}`),
  errorCorrection: z
    .enum(['L', 'M', 'Q', 'H'])
    .optional()
    .describe(`QRコードの誤り訂正レベル。省略すると ${DEFAULTS.qrErrorCorrection}`),
};

/** 画像の枠への収め方。image 部品と表の列の画像（columnImageSchema）で共通。 */
export const imageFitSchema = z
  .enum(['contain', 'cover'])
  .describe(
    `枠への収め方。contain は全体を収める、cover は枠を埋める。省略すると ${DEFAULTS.imageFit}`,
  );

/**
 * 部品を回す角度。時計回りに 90 度単位。
 * 位置と大きさ（xMm・yMm・widthMm・heightMm）は回した後の、用紙の上での枠を書く。
 */
export const rotationShape = {
  rotateDeg: z
    .union([z.literal(0), z.literal(90), z.literal(180), z.literal(270)])
    .optional()
    .describe(
      `時計回りに回す角度（0・90・180・270）。widthMm・heightMm は回した後の用紙の上での枠で、90・270 では中身の幅と高さが入れ替わる。省略すると ${DEFAULTS.rotateDeg}`,
    ),
};

/** 書体の指定。text と表で共通。 */
export const fontShape = {
  font: fontSchema
    .optional()
    .describe('この部品の書体。省略すると帳票全体の書体（帳票定義の font）'),
};

export const boxStyleShape = {
  fill: colorSchema.optional().describe('塗りの色'),
  stroke: colorSchema.optional().describe('枠線の色'),
  strokeWidthMm: lineMmSchema.optional().describe('枠線の太さ（mm）'),
};
