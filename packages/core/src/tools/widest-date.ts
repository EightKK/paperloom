import type { DateFormat } from '../definition/value-format.js';
import { formatDate } from '../values/format-date.js';

/**
 * 試験用の印字データ（generateSampleData）の日付。項目に当てる日付の書式で、いちばん長い文字になる日を選ぶ。
 *
 * 書式によって長くなる日が違う。英語の月名は September、曜日は Wednesday がいちばん長いが、数字の月
 * （yyyy年M月d日・M/d）では 9月 より 12月 が1文字長い。和暦の yyyy は、元号の年が2桁になる年のほうが長い。
 * どれか1つの日に決めると、ほかの書式のはみ出しを見落とすので、候補の日を書式で実際に文字にして比べる。
 */

/** 書式がない・どの日も同じ長さのときの日付。英語の月名（September）と曜日（Wednesday）がいちばん長い日。 */
export const WIDEST_DATE = '2026-09-30';

/** 候補の年。2026 年（令和8年）と、元号の年が2桁になる 2028 年（令和10年）。 */
const CANDIDATE_YEARS = [2026, 2028];
/** 月ごとの候補の日。7日続けて、すべての曜日を含める。日はどれも2桁（2月にもある日）。 */
const FIRST_CANDIDATE_DAY = 22;
const DAYS_PER_WEEK = 7;
const MONTHS = 12;

/** 候補の日。同じ長さなら先のものを選ぶので、WIDEST_DATE を先頭に置く。 */
const CANDIDATES: readonly string[] = [
  WIDEST_DATE,
  ...CANDIDATE_YEARS.flatMap((year) =>
    Array.from({ length: MONTHS }, (_, month) =>
      Array.from({ length: DAYS_PER_WEEK }, (__, offset) =>
        [
          String(year),
          String(month + 1).padStart(2, '0'),
          String(FIRST_CANDIDATE_DAY + offset).padStart(2, '0'),
        ].join('-'),
      ),
    ).flat(),
  ),
];

/**
 * 書式で文字にしたときの長さ（書式が複数なら合計）がいちばん長くなる日付（YYYY-MM-DD）。
 *
 * @param formats 項目に当てる日付の書式。空なら WIDEST_DATE
 * @example widestDateOf([{ type: 'date', pattern: 'M/d' }]) // '2026-10-22'（10/22 は 9/30 より長い）
 */
export function widestDateOf(formats: readonly DateFormat[]): string {
  if (formats.length === 0) {
    return WIDEST_DATE;
  }
  let widest = WIDEST_DATE;
  let widestLength = -1;
  for (const date of CANDIDATES) {
    const length = formats.reduce((total, format) => total + lengthOf(formatDate(date, format)), 0);
    if (length > widestLength) {
      widest = date;
      widestLength = length;
    }
  }
  return widest;
}

/** 文字の数（サロゲートペアも1文字に数える）。 */
function lengthOf(text: string): number {
  return [...text].length;
}
