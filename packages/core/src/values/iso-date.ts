/**
 * 印字データの日付（YYYY-MM-DD の文字列）を扱う関数。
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

/** 年月日を、その日の 0 時（UTC）の Date にする。存在しない日付は次の月などに繰り越す。 */
export function toUtcDate(date: CalendarDate): Date {
  // Date.UTC は 0〜99 年を 1900〜1999 年として扱うので、年は setUTCFullYear で入れ直す
  // （そうしないと 0099-01-01 が 1999年になる。Java の LocalDate は 0〜9999 年をそのまま扱う）。
  const utc = new Date(0);
  utc.setUTCFullYear(date.year, date.month - 1, date.day);
  return utc;
}
