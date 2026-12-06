import { z } from 'zod';
import { barcodeOptionsShape, barcodeSymbologySchema, valueTextShape } from './component-shapes.js';
import { conditionSchema } from './condition.js';
import { DEFAULTS } from './defaults.js';
import {
  colorSchema,
  fieldReferenceSchema,
  horizontalAlignSchema,
  positiveLengthMmSchema,
} from './primitives.js';

/**
 * 一覧を行として描く表の部品（table・fixedTable）で共通に使う項目の組とスキーマ。
 * 表の部品そのものは table-components.ts で定義する。
 */

export const columnHeaderSchema = z
  .string()
  .describe(
    '列の見出し。$text.名前 と書くと、帳票定義の texts の文言を使う（派生定義で言語を変えるとき）',
  );

/** 列の値を、文字の代わりにバーコードで描く指定。 */
export const columnBarcodeSchema = z
  .object({
    symbology: barcodeSymbologySchema,
    heightMm: positiveLengthMmSchema
      .optional()
      .describe(
        `バーコードの高さ（mm）。table で使い、省略すると ${DEFAULTS.tableBarcodeHeightMm}。fixedTable では行の高さに合わせる`,
      ),
    ...barcodeOptionsShape,
  })
  .strict()
  .describe(
    '列の値を、文字の代わりにバーコードで描く。値には format だけを当てる（prefix・suffix は付けない）。値が空の行には描かない',
  );

/** 罫線の引き方。table と fixedTable で共通。 */
export const tableBordersSchema = z
  .enum(['all', 'horizontal', 'outer', 'none'])
  .optional()
  .describe(`罫線の引き方。省略すると ${DEFAULTS.tableBorders}`);

/** 1つの表に書ける行の書式の上限。条件の数がこれを超える表は、データの側で行の種類をまとめる。 */
export const MAX_ROW_STYLES = 20;

/** 行の値で変える、行の書式（背景・文字の色・太さ）。 */
export const rowStyleSchema = z
  .object({
    when: conditionSchema.describe(
      'この書式を使う条件。field には一覧の行の項目名だけを書く（$ で始まる参照は使えない）',
    ),
    fill: colorSchema
      .optional()
      .describe('行の背景の色。列の backgroundColor と stripeFill より優先する'),
    color: colorSchema.optional().describe('行の文字の色。列の color より優先する'),
    bold: z.boolean().optional().describe('行の文字を太字にするか'),
  })
  .strict()
  .describe('行の書式。when を満たす行の背景・文字の色・太さを変える');

/** table と fixedTable に共通の、行の書式の一覧。 */
export const rowStylesShape = {
  rowStyles: z
    .array(rowStyleSchema)
    .min(1)
    .max(MAX_ROW_STYLES)
    .optional()
    .describe(
      '行の値による行の書式。上から順に条件を確かめ、最初に満たしたものだけを使う（例：状態が作業中の行を黄色に、変換の側で入れた小計の行を太字に）',
    ),
};

/**
 * 列の下段（2段の明細）に書ける項目。table と fixedTable に共通。
 * 幅・色・背景は列のものを使い、バーコードと hideRepeated は上段（列そのもの）にだけ書ける。
 * 下段ごとに変えたい形が出てきたら、ここに項目を足す（項目の追加は互換性を保つ変更）。
 */
export const lowerCellShape = {
  header: z
    .string()
    .describe(
      '下段の見出し。$text.名前 と書くと、帳票定義の texts の文言を使う（派生定義で言語を変えるとき）',
    ),
  field: fieldReferenceSchema.describe('下段に描く、一覧の行の項目名'),
  align: horizontalAlignSchema.optional(),
  ...valueTextShape,
};

/** lower のない列が上下2段をつないだ1つのセルになることと、hideRepeated との関係。両方の表に共通の説明。 */
export const LOWER_CELL_RULES =
  'lower を書いた列は上下2段に分かれ、列の header・field などを上段に、lower を下段に描く。表の中に lower を書いた列が1つでもあると、lower のない列は上下2段をつないだ1つのセルになる';
