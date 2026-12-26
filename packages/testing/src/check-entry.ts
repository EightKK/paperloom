import type { TraceEntry } from '@paperloom/core';
import { DEFAULT_TOLERANCE_MM, type FormTestAssertion } from './form-test.js';
import type { FormTestFailureCode } from './form-test-failure.js';

/** 記録1件を期待値と比べて違ったこと。 */
export interface EntryMismatch {
  readonly code: FormTestFailureCode;
  readonly expected?: unknown;
  readonly actual?: unknown;
  /** 期待値と実測値が、印字データの値を含むか。 */
  readonly containsData?: true;
}

/** 記録の小数は丸めてあるので、許す差ちょうどを、計算の誤差で失敗にしない。 */
const ROUNDING_MM = 1e-6;

/**
 * 記録1件を、期待値の value・text・sourceField・boundsMm・minFontPt と比べる。
 *
 * @param isPaged ページと位置を測れる記録か
 */
export function checkEntry(
  entry: TraceEntry,
  expected: FormTestAssertion,
  isPaged: boolean,
): EntryMismatch[] {
  return [
    ...checkData('value', expected.value, entry.value),
    ...checkData('text', expected.text, entry.displayText),
    ...checkSourceField(expected.sourceField, entry.sourceField),
    ...(isPaged ? checkBounds(expected, entry.boundsMm) : []),
    ...checkMinFont(expected.minFontPt, entry),
  ];
}

function checkData(code: 'value' | 'text', expected: unknown, actual: unknown): EntryMismatch[] {
  if (expected === undefined || expected === actual) return [];
  // 値の参照元のない部品には value がない。値を記録しなかったときと同じく、確かめられない。
  if (actual === undefined || (code === 'text' && actual === null))
    return [{ code: 'undetermined' }];
  return [{ code, expected, actual, containsData: true }];
}

function checkSourceField(expected: string | undefined, actual: string | undefined) {
  if (expected === undefined || expected === actual) return [];
  return [{ code: 'source_field' as const, expected, actual: actual ?? null }];
}

function checkBounds(
  { boundsMm, toleranceMm = DEFAULT_TOLERANCE_MM }: FormTestAssertion,
  actual: TraceEntry['boundsMm'],
): EntryMismatch[] {
  if (boundsMm === undefined) return [];
  if (actual === undefined || actual === null) return [{ code: 'undetermined' }];
  const names = ['x', 'y', 'width', 'height'] as const;
  const isClose = names.every((name) => {
    const length = boundsMm[name];
    return length === undefined || Math.abs(length - actual[name]) <= toleranceMm + ROUNDING_MM;
  });
  return isClose ? [] : [{ code: 'bounds', expected: boundsMm, actual }];
}

/** 文字の大きさの下限を確かめる。文字を描かないものは対象にしない。 */
export function checkMinFont(minFontPt: number | undefined, entry: TraceEntry): EntryMismatch[] {
  if (minFontPt === undefined) return [];
  if (entry.fontPt === undefined || entry.fontPt === null) return [{ code: 'undetermined' }];
  return entry.fontPt >= minFontPt
    ? []
    : [{ code: 'min_font', expected: minFontPt, actual: entry.fontPt }];
}
