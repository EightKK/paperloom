import { z } from 'zod';
import { DEFAULTS } from './defaults.js';
import { identifierSchema } from './primitives.js';
import { ownValue } from '../values/own-value.js';

/**
 * 値を文字にするときの書式。
 * 部品に直接書くことも、帳票定義の formats に名前を付けて置き、部品から名前で参照することもできる。
 * 名前で参照すると、帳票定義の先頭の設定を変えるだけで、同じデータの見せ方を変えられる。
 */

/** 小数の桁数の上限。帳票で7桁以上の小数を表示する用途は想定しない。 */
export const MAX_FRACTION_DIGITS = 6;

/** 整数部の最小桁数（0埋め）の上限。Intl.NumberFormat の上限に合わせる。 */
export const MAX_INTEGER_DIGITS = 21;

/** 文字の桁そろえの上限。帳票の1項目で、これより長くそろえる用途は想定しない。 */
export const MAX_PAD_LENGTH = 50;

/**
 * 桁そろえで埋める文字の形：サロゲートを除く BMP の1文字。
 * 文字の長さは JavaScript では UTF-16 の単位、Java の検証（JSON Schema）ではコードポイントで数えるため、
 * 長さだけでは 𠮷 のようなサロゲートペアの文字を Java だけが受け付ける。どちらの数え方でも同じ結果になる
 * 文字の範囲で書く（フラグ u は JSON Schema の pattern に写らないので使わない）。
 */
const PAD_CHAR_PATTERN = /^[\u0000-\uD7FF\uE000-\uFFFF]$/;

const PAD_CHAR_MESSAGE = '1文字で指定してください（𠮷 や絵文字のような4バイトの文字は使えません）';

export const numberFormatSchema = z
  .object({
    type: z.literal('number'),
    fractionDigits: z
      .number()
      .int()
      .min(0)
      .max(MAX_FRACTION_DIGITS)
      .optional()
      .describe('小数の桁数。省略すると値のまま'),
    grouping: z
      .boolean()
      .optional()
      .describe(`3桁ごとの区切りを入れるか。省略すると ${DEFAULTS.numberGrouping}`),
    minIntegerDigits: z
      .number()
      .int()
      .min(1)
      .max(MAX_INTEGER_DIGITS)
      .optional()
      .describe('整数部の最小桁数。足りない桁を 0 で埋める（123 を 5 桁で 00123）'),
    negative: z
      .enum(['minus', 'triangle', 'blackTriangle', 'parentheses'])
      .optional()
      .describe(
        `負の数の表し方。minus は -100、triangle は △100、blackTriangle は ▲100、parentheses は (100)。省略すると ${DEFAULTS.numberNegative}`,
      ),
  })
  .strict()
  .describe('数値の書式');

export const dateFormatSchema = z
  .object({
    type: z.literal('date'),
    pattern: z
      .string()
      .min(1)
      .describe(
        '日付の形。yyyy・yy（年）、MMMM・MMM（月の名前）、MM・M（月）、dd・d（日）、EEEE・EEE（曜日）を置き換える。例：yyyy/MM/dd、yyyy年M月d日（EEE）、MMM d, yyyy',
      ),
    locale: z
      .enum(['ja', 'en'])
      .optional()
      .describe(
        `月の名前と曜日の言語。ja は「12月」「金」、en は「Dec」「Fri」。省略すると ${DEFAULTS.dateLocale}`,
      ),
    calendar: z
      .enum(['gregorian', 'japanese'])
      .optional()
      .describe(
        `暦。japanese にすると yyyy が「令和8」のような元号と年になる（最初の年は「令和元」。1873-01-01 より前は西暦）。省略すると ${DEFAULTS.dateCalendar}`,
      ),
  })
  .strict()
  .describe('日付の書式。入力は YYYY-MM-DD の文字列');

export const textFormatSchema = z
  .object({
    type: z.literal('text'),
    padStart: z
      .object({
        length: z.number().int().min(1).max(MAX_PAD_LENGTH).describe('そろえる桁数'),
        char: z
          .string()
          .length(1)
          .regex(PAD_CHAR_PATTERN, PAD_CHAR_MESSAGE)
          .optional()
          .describe(
            `埋める文字。1文字で、𠮷 や絵文字のような4バイトの文字（サロゲートペア）は使えない。省略すると ${DEFAULTS.padStartChar}`,
          ),
      })
      .strict()
      .optional()
      .describe('左側を埋めて桁をそろえる（123 を 8 桁で 00000123）。桁数より長い値はそのまま'),
  })
  .strict()
  .describe('文字の書式。品番などの桁そろえに使う');

export const mapFormatSchema = z
  .object({
    type: z.literal('map'),
    entries: z
      .record(z.string(), z.string())
      .describe('値と表示する文字の対応表。値は文字にしてから照らす（数値の 1 は "1"）'),
    fallback: z
      .string()
      .optional()
      .describe('対応表にない値のときに表示する文字。省略すると値をそのまま表示する'),
  })
  .strict()
  .describe('コード値を表示名に変える書式（"1" を「出荷済」に、など）');

export const valueFormatSchema = z
  .discriminatedUnion('type', [
    numberFormatSchema,
    dateFormatSchema,
    textFormatSchema,
    mapFormatSchema,
  ])
  .meta({ id: 'PaperloomValueFormat', description: '値の書式' });

/** 部品が書く書式。書式そのものか、帳票定義の formats に置いた書式の名前。 */
export const formatSpecSchema = z
  .union([valueFormatSchema, identifierSchema.describe('帳票定義の formats に置いた書式の名前')])
  .describe('値の書式。書式を直接書くか、帳票定義の formats に置いた書式の名前を書く');

export type NumberFormat = z.infer<typeof numberFormatSchema>;
export type DateFormat = z.infer<typeof dateFormatSchema>;
export type TextFormat = z.infer<typeof textFormatSchema>;
export type MapFormat = z.infer<typeof mapFormatSchema>;
export type ValueFormat = z.infer<typeof valueFormatSchema>;
export type FormatSpec = z.infer<typeof formatSpecSchema>;

/** 帳票定義の formats（名前付きの書式）。 */
export type NamedFormats = Readonly<Record<string, ValueFormat>>;

/** 部品の書式を、名前の参照なら formats から探して返す。見つからなければ undefined。 */
export function resolveFormat(
  spec: FormatSpec | undefined,
  formats: NamedFormats = {},
): ValueFormat | undefined {
  return typeof spec === 'string' ? ownValue(formats, spec) : spec;
}
