import { DEFAULTS } from '../definition/defaults.js';
import type { ScalarValue } from '../definition/form-data.js';
import type {
  FormatSpec,
  MapFormat,
  NamedFormats,
  NumberFormat,
  TextFormat,
  ValueFormat,
} from '../definition/value-format.js';
import { formatDate } from './format-date.js';
import { ownValue } from './own-value.js';
import { resolveFormat } from './resolve-format.js';

/** 書式で桁数を指定しないときに表示する、小数の最大桁数。 */
const MAX_DISPLAY_FRACTION_DIGITS = 6;

/** 値を文字にするときの指定。text 部品と表の列が持つ項目と同じ。 */
export interface ValueTextOptions {
  /** 書式そのものか、帳票定義の formats に置いた書式の名前。 */
  readonly format?: FormatSpec | undefined;
  readonly prefix?: string | undefined;
  readonly suffix?: string | undefined;
  readonly emptyText?: string | undefined;
}

/**
 * 値を、書式・前後の文言を付けた表示用の文字にする。
 * 値が空（null・undefined・空文字）なら emptyText を返し、前後の文言は付けない。
 * 書式に合わない値（数値の書式に文字が来た、など）は、そのまま文字にする。
 *
 * @param formats 帳票定義の formats。format に名前が書かれているときに使う
 *
 * @example formatValue(1250, { format: { type: 'number' }, suffix: ' 個' }) // '1,250 個'
 * @example formatValue('2026-12-04', { format: 'date' }, { date: { type: 'date', pattern: 'yyyy/MM/dd' } })
 */
export function formatValue(
  value: ScalarValue | undefined,
  options: ValueTextOptions = {},
  formats: NamedFormats = {},
): string {
  if (value === undefined || value === null || value === '') {
    return options.emptyText ?? '';
  }
  const text = applyFormat(value, resolveFormat(options.format, formats));
  return `${options.prefix ?? ''}${text}${options.suffix ?? ''}`;
}

function applyFormat(value: string | number | boolean, format: ValueFormat | undefined): string {
  switch (format?.type) {
    case 'number':
      return formatNumber(value, format);
    case 'date':
      return typeof value === 'string' ? formatDate(value, format) : String(value);
    case 'text':
      return formatText(String(value), format);
    case 'map':
      return formatMap(String(value), format);
    case undefined:
      return String(value);
  }
}

/**
 * 数として読む文字列。前後の半角の空白・タブ・改行と、10進の表記（符号・小数点・指数）だけを認める。
 * Number() の 0x・0b や、Java の 12f・16進の浮動小数のように、実装ごとに読み方が違う表記を数にしないため
 * （Java の ScalarValues と同じ規則）。
 * 整数部と小数部の桁は、間に必ず小数点を挟む形で書く。\d+\.?\d* のように続けて書くと、長い数字の列が合わないときに
 * 分け方をすべて試し、桁の数の2乗の時間がかかる。
 */
const DECIMAL_TEXT = /^[ \t\r\n]*[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?[ \t\r\n]*$/;

function toNumber(value: string | number | boolean): number {
  if (typeof value === 'number') return value;
  if (typeof value === 'string' && DECIMAL_TEXT.test(value)) return Number(value);
  return Number.NaN;
}

/**
 * 書式の指定ごとの Intl.NumberFormat。作るのに時間がかかる（1つ数十マイクロ秒）一方、描画と印字データの検証は
 * 数値の値ごとに書式を当てる（明細が何万行にもなる）ので、同じ指定のものを使い回す。
 * 指定の組（区切り・整数部の桁数・小数の桁数）はスキーマで上限があるので、表は大きくならない。
 */
const numberFormatters = new Map<string, Intl.NumberFormat>();

function numberFormatterOf(format: NumberFormat): Intl.NumberFormat {
  const useGrouping = format.grouping ?? DEFAULTS.numberGrouping;
  const key = `${useGrouping}/${format.minIntegerDigits}/${format.fractionDigits}`;
  const cached = numberFormatters.get(key);
  if (cached !== undefined) {
    return cached;
  }
  const formatter = new Intl.NumberFormat('ja-JP', {
    useGrouping,
    minimumIntegerDigits: format.minIntegerDigits,
    minimumFractionDigits: format.fractionDigits,
    maximumFractionDigits: format.fractionDigits ?? MAX_DISPLAY_FRACTION_DIGITS,
  });
  numberFormatters.set(key, formatter);
  return formatter;
}

function formatNumber(value: string | number | boolean, format: NumberFormat): string {
  const number = toNumber(value);
  if (!Number.isFinite(number)) {
    return String(value);
  }
  const magnitude = numberFormatterOf(format).format(Math.abs(number));
  // 丸めた結果が 0 になる負の数（-0.001 を小数0桁など）は、符号を付けない。
  const isNegative = number < 0 && Number(magnitude.replaceAll(',', '')) !== 0;
  return isNegative
    ? withNegativeSign(magnitude, format.negative ?? DEFAULTS.numberNegative)
    : magnitude;
}

function withNegativeSign(magnitude: string, style: NonNullable<NumberFormat['negative']>): string {
  switch (style) {
    case 'minus':
      return `-${magnitude}`;
    case 'triangle':
      return `△${magnitude}`;
    case 'blackTriangle':
      return `▲${magnitude}`;
    case 'parentheses':
      return `(${magnitude})`;
  }
}

function formatText(value: string, format: TextFormat): string {
  if (format.padStart === undefined) {
    return value;
  }
  return value.padStart(format.padStart.length, format.padStart.char ?? DEFAULTS.padStartChar);
}

function formatMap(value: string, format: MapFormat): string {
  return ownValue(format.entries, value) ?? format.fallback ?? value;
}
