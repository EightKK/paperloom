/**
 * 印字データの日付（YYYY-MM-DD の文字列）、日時（YYYY-MM-DDTHH:mm・YYYY-MM-DDTHH:mm:ss の文字列）と
 * 時刻（HH:mm・HH:mm:ss の文字列）を扱う関数。
 * 時差による日付のずれを避けるため、Date は UTC として扱う。
 */

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;

export interface CalendarDate {
  readonly year: number;
  readonly month: number;
  readonly day: number;
}

/** YYYY-MM-DD の文字列を年月日にする。存在しない日付（2月30日など）は undefined。 */
export function parseIsoDate(text: string): CalendarDate | undefined {
  const match = ISO_DATE.exec(text);
  if (match === null) {
    return undefined;
  }
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = toUtcDate({ year, month, day });
  const isRealDate =
    date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day;
  return isRealDate ? { year, month, day } : undefined;
}

/** 時刻（時差を付けない、その土地の時刻）。秒のない値（HH:mm）は 0 秒とする。 */
export interface ClockTime {
  readonly hour: number;
  readonly minute: number;
  readonly second: number;
}

/**
 * 日時。時差（Z・+09:00）の付いた値は受け付けない。ブラウザとサーバで時間帯が違うと、同じ値が違う時刻に
 * 描かれるため。
 */
export interface CalendarDateTime extends ClockTime {
  readonly date: CalendarDate;
}

const ISO_TIME = /^(\d{2}):(\d{2})(?::(\d{2}))?$/;
const ISO_DATE_TIME = /^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2}(?::\d{2})?)$/;

/** HH:mm か HH:mm:ss の文字列を時刻にする。存在しない時刻（24時・60分・60秒など）は undefined。 */
export function parseIsoTime(text: string): ClockTime | undefined {
  const match = ISO_TIME.exec(text);
  if (match === null) {
    return undefined;
  }
  const [hour, minute, second] = [Number(match[1]), Number(match[2]), Number(match[3] ?? '0')];
  return hour > 23 || minute > 59 || second > 59 ? undefined : { hour, minute, second };
}

/**
 * YYYY-MM-DDTHH:mm か YYYY-MM-DDTHH:mm:ss の文字列を日時にする。存在しない日付・時刻（24時・60分・60秒など）は
 * undefined。
 */
export function parseIsoDateTime(text: string): CalendarDateTime | undefined {
  const match = ISO_DATE_TIME.exec(text);
  if (match === null) {
    return undefined;
  }
  const date = parseIsoDate(match[1] ?? '');
  const time = parseIsoTime(match[2] ?? '');
  return date === undefined || time === undefined ? undefined : { date, ...time };
}

/** 年月日を、その日の 0 時（UTC）の Date にする。存在しない日付は次の月などに繰り越す。 */
export function toUtcDate(date: CalendarDate): Date {
  // Date.UTC は 0〜99 年を 1900〜1999 年として扱うので、年は setUTCFullYear で入れ直す
  // （そうしないと 0099-01-01 が 1999年になる。Java の LocalDate は 0〜9999 年をそのまま扱う）。
  const utc = new Date(0);
  utc.setUTCFullYear(date.year, date.month - 1, date.day);
  return utc;
}
