import { DEFAULTS } from '../definition/defaults.js';
import type { DateFormat } from '../definition/value-format.js';
import {
  parseIsoDate,
  parseIsoDateTime,
  parseIsoTime,
  toUtcDate,
  type CalendarDate,
  type ClockTime,
} from './iso-date.js';

/**
 * 日付（YYYY-MM-DD）、日時（YYYY-MM-DDTHH:mm・YYYY-MM-DDTHH:mm:ss）と時刻（HH:mm・HH:mm:ss）を、書式の
 * pattern に従って文字にする。
 *
 * | トークン | 意味 | ja | en |
 * |---|---|---|---|
 * | yyyy・yy | 年（4桁・2桁）。和暦なら yyyy は「令和8」（最初の年は「令和元」） | 2026 | 2026 |
 * | MMMM・MMM | 月の名前（長い・短い） | 12月 | December・Dec |
 * | MM・M | 月（2桁・そのまま） | 12 | 12 |
 * | dd・d | 日（2桁・そのまま） | 04 | 04 |
 * | EEEE・EEE | 曜日（長い・短い） | 金曜日・金 | Friday・Fri |
 * | HH・H | 時（24時間。2桁・そのまま）。日時・時刻の値だけ | 09・9 | 09・9 |
 * | hh・h | 時（12時間。2桁・そのまま。0時と12時は 12）。日時・時刻の値だけ | 09・9 | 09・9 |
 * | mm・m | 分（2桁・そのまま）。日時・時刻の値だけ | 05・5 | 05・5 |
 * | ss | 秒（2桁）。日時・時刻の値だけ | 00 | 00 |
 * | a | 午前・午後。日時・時刻の値だけ | 午前 | AM |
 *
 * 時刻の値（HH:mm）では、日付のトークンは置き換えず、そのままの文字にする。時刻のトークンが1つもない書式
 * （yyyy/MM/dd など）では、値をそのまま返す（書式の文字だけが出て値が消えないように。読めない値と同じ扱い）。
 */
const DATE_TOKENS = /yyyy|yy|MMMM|MMM|MM|M|dd|d|EEEE|EEE/g;

/**
 * 日時の値に使うトークン。時刻のトークンは日時の値にだけ当て、日付の値ではそのままの文字にする
 * （今までの日付の書式に書かれた h・m・a などの文字を変えないため）。
 */
const DATE_TIME_TOKENS = /yyyy|yy|MMMM|MMM|MM|M|dd|d|EEEE|EEE|HH|H|hh|h|mm|m|ss|a/g;

/** 時刻の値に使うトークン。 */
const TIME_ONLY_TOKENS = /HH|H|hh|h|mm|m|ss|a/g;

/**
 * 書式が時刻を書くか（HH・H・hh・mm・ss のどれかがある）。日付の値に時刻の書式を当てていないかの検証に使う。
 * 1文字の h・m と a は見ない。日付の書式では今まで文字のまま出していたので（4th・am など）、警告にすると
 * 正しい書式まで知らせてしまうため。
 */
const TIME_TOKENS = /H|hh|mm|ss/;

/**
 * 書式が日付を書くか（yyyy・yy・M・d・EEE のどれかがある）。時刻の値に日付の書式を当てていないかの検証に使う。
 * M と d は、日付・日時の値ではいつもトークンとして読む文字なので、1文字でも日付を書くつもりと見なす。
 */
const DATE_PART_TOKENS = /yy|M|d|EEE/;

export function hasTimeTokens(pattern: string): boolean {
  return TIME_TOKENS.test(pattern);
}

export function hasDateTokens(pattern: string): boolean {
  return DATE_PART_TOKENS.test(pattern);
}

/**
 * 和暦にする最初の日（明治6年1月1日）。この日に太陽暦に改めたので、それより前の日付は元号の年と1対1に
 * 対応しない。Intl は旧暦の元号（慶応など）を出し、Java（java.time）は扱えないので、両方とも西暦で書く。
 */
const FIRST_JAPANESE_CALENDAR_DATE: CalendarDate = { year: 1873, month: 1, day: 1 };

export function formatDate(value: string, format: DateFormat): string {
  const locale = format.locale ?? DEFAULTS.dateLocale;
  const date = parseIsoDate(value);
  if (date !== undefined) {
    return format.pattern.replace(DATE_TOKENS, (token) => tokenText(token, date, format, locale));
  }
  const dateTime = parseIsoDateTime(value);
  if (dateTime === undefined) {
    const time = parseIsoTime(value);
    return time === undefined || format.pattern.search(TIME_ONLY_TOKENS) === -1
      ? value
      : format.pattern.replace(
          TIME_ONLY_TOKENS,
          (token) => timeTokenText(token, time, locale) ?? token,
        );
  }
  return format.pattern.replace(
    DATE_TIME_TOKENS,
    (token) =>
      timeTokenText(token, dateTime, locale) ?? tokenText(token, dateTime.date, format, locale),
  );
}

/** 時刻のトークンの文字。時刻のトークンでなければ undefined（日付のトークン）。 */
function timeTokenText(token: string, time: ClockTime, locale: 'ja' | 'en'): string | undefined {
  const twelveHour = time.hour % 12 === 0 ? 12 : time.hour % 12;
  switch (token) {
    case 'HH':
      return twoDigits(time.hour);
    case 'H':
      return String(time.hour);
    case 'hh':
      return twoDigits(twelveHour);
    case 'h':
      return String(twelveHour);
    case 'mm':
      return twoDigits(time.minute);
    case 'm':
      return String(time.minute);
    case 'ss':
      return twoDigits(time.second);
    case 'a':
      return MERIDIEM[locale][time.hour < 12 ? 0 : 1];
    default:
      return undefined;
  }
}

/**
 * 午前・午後の文字。Intl の dayPeriod は版によって「午前」「AM」「a.m.」などに変わるので、表で持つ
 * （Java と同じ結果にするため）。
 */
const MERIDIEM = { ja: ['午前', '午後'], en: ['AM', 'PM'] } as const;

function twoDigits(value: number): string {
  return String(value).padStart(2, '0');
}

function tokenText(
  token: string,
  date: CalendarDate,
  format: DateFormat,
  locale: 'ja' | 'en',
): string {
  switch (token) {
    case 'yyyy':
      return format.calendar === 'japanese' ? japaneseEraYear(date) : westernYear(date);
    case 'yy':
      return String(date.year % 100).padStart(2, '0');
    case 'MMMM':
      return dateName(date, locale, { month: 'long' });
    case 'MMM':
      return dateName(date, locale, { month: 'short' });
    case 'MM':
      return String(date.month).padStart(2, '0');
    case 'M':
      return String(date.month);
    case 'dd':
      return String(date.day).padStart(2, '0');
    case 'EEEE':
      return dateName(date, locale, { weekday: 'long' });
    case 'EEE':
      return dateName(date, locale, { weekday: 'short' });
    default:
      return String(date.day);
  }
}

const INTL_LOCALES = { ja: 'ja-JP', en: 'en-US' } as const;

/** 和暦の元号と年を読むときの Intl の言語。帳票の書式の locale によらず日本語で書く。 */
const JAPANESE_ERA_LOCALE = 'ja-JP-u-ca-japanese';

/**
 * 指定ごとの Intl.DateTimeFormat。作るのに時間がかかる一方、描画と印字データの検証は日付の値ごとに書式を当てるので、
 * 同じ指定のものを使い回す（format-value.ts の Intl.NumberFormat と同じ）。指定は、言語と、月・曜日の長い名前と
 * 短い名前、元号の組だけなので、表は大きくならない。
 */
const dateFormatters = new Map<string, Intl.DateTimeFormat>();

/** 時差で日付がずれないよう UTC で扱う Intl.DateTimeFormat。 */
function dateFormatterOf(
  intlLocale: string,
  options: Intl.DateTimeFormatOptions,
): Intl.DateTimeFormat {
  const key = `${intlLocale}/${options.month}/${options.weekday}/${options.era}`;
  const cached = dateFormatters.get(key);
  if (cached !== undefined) {
    return cached;
  }
  const formatter = new Intl.DateTimeFormat(intlLocale, { ...options, timeZone: 'UTC' });
  dateFormatters.set(key, formatter);
  return formatter;
}

/** 月や曜日の名前。表を自前で持たず Intl を使う。 */
function dateName(
  date: CalendarDate,
  locale: 'ja' | 'en',
  options: Intl.DateTimeFormatOptions,
): string {
  return dateFormatterOf(INTL_LOCALES[locale], options).format(toUtcDate(date));
}

/** 西暦の年。ISO 8601 と同じく4桁にそろえる（99年は 0099）。 */
function westernYear(date: CalendarDate): string {
  return String(date.year).padStart(4, '0');
}

function isBefore(date: CalendarDate, other: CalendarDate): boolean {
  return toUtcDate(date).getTime() < toUtcDate(other).getTime();
}

/**
 * 元号と年（例：令和8）。Intl の和暦を使い、元号の表を自前で持たない。元号の最初の年は「元」と書く（令和元）。
 * Intl の年は、書式や Intl（ICU）の版によって「1」にも「元」にもなるので、数にしてから決める
 * （Java と同じ結果にするため）。
 */
function japaneseEraYear(date: CalendarDate): string {
  if (isBefore(date, FIRST_JAPANESE_CALENDAR_DATE)) {
    return westernYear(date);
  }
  const parts = dateFormatterOf(JAPANESE_ERA_LOCALE, {
    era: 'long',
    year: 'numeric',
  }).formatToParts(toUtcDate(date));
  const era = parts.find((part) => part.type === 'era')?.value ?? '';
  const year = parts.find((part) => part.type === 'year')?.value ?? '';
  const yearOfEra = year === '元' ? 1 : Number(year);
  return `${era}${yearOfEra === 1 ? '元' : yearOfEra}`;
}
