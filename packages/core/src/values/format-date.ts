import { DEFAULTS } from '../definition/defaults.js';
import type { DateFormat } from '../definition/value-format.js';
import { parseIsoDate, toUtcDate, type CalendarDate } from './iso-date.js';

/**
 * 日付（YYYY-MM-DD）を、書式の pattern に従って文字にする。
 *
 * | トークン | 意味 | ja | en |
 * |---|---|---|---|
 * | yyyy・yy | 年（4桁・2桁）。和暦なら yyyy は「令和8」（最初の年は「令和元」） | 2026 | 2026 |
 * | MMMM・MMM | 月の名前（長い・短い） | 12月 | December・Dec |
 * | MM・M | 月（2桁・そのまま） | 12 | 12 |
 * | dd・d | 日（2桁・そのまま） | 04 | 04 |
 * | EEEE・EEE | 曜日（長い・短い） | 金曜日・金 | Friday・Fri |
 */
const TOKENS = /yyyy|yy|MMMM|MMM|MM|M|dd|d|EEEE|EEE/g;

/**
 * 和暦にする最初の日（明治6年1月1日）。この日に太陽暦に改めたので、それより前の日付は元号の年と1対1に
 * 対応しない。Intl は旧暦の元号（慶応など）を出し、Java（java.time）は扱えないので、両方とも西暦で書く。
 */
const FIRST_JAPANESE_CALENDAR_DATE: CalendarDate = { year: 1873, month: 1, day: 1 };

export function formatDate(value: string, format: DateFormat): string {
  const date = parseIsoDate(value);
  if (date === undefined) {
    return value;
  }
  const locale = format.locale ?? DEFAULTS.dateLocale;
  return format.pattern.replace(TOKENS, (token) => tokenText(token, date, format, locale));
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

/** 月や曜日の名前。表を自前で持たず Intl を使う。時差で日付がずれないよう UTC で扱う。 */
function dateName(
  date: CalendarDate,
  locale: 'ja' | 'en',
  options: Intl.DateTimeFormatOptions,
): string {
  return new Intl.DateTimeFormat(INTL_LOCALES[locale], { ...options, timeZone: 'UTC' }).format(
    toUtcDate(date),
  );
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
  const parts = new Intl.DateTimeFormat('ja-JP-u-ca-japanese', {
    era: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  }).formatToParts(toUtcDate(date));
  const era = parts.find((part) => part.type === 'era')?.value ?? '';
  const year = parts.find((part) => part.type === 'year')?.value ?? '';
  const yearOfEra = year === '元' ? 1 : Number(year);
  return `${era}${yearOfEra === 1 ? '元' : yearOfEra}`;
}
