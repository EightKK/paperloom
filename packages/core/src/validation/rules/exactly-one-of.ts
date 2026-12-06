import { createError, type Issue } from '../issue.js';

/**
 * どちらか1つだけを書く項目（text と field、src と field など）が、ちょうど1つ書かれているか。
 * スキーマ（zod）では項目ごとに省略できるとしか表せないので、意味の検証で確かめる。
 * 書いていない（undefined の）項目は数えない。
 *
 * @param values 1つだけを書く項目の値
 * @param message 0個か2個以上のときに知らせる文
 * @returns ちょうど1つなら空、そうでなければ schema.exactly_one_of を1件
 * @example checkExactlyOneOf([watermark.text, watermark.field], '/watermark', 'text か field のどちらか1つを指定してください')
 */
export function checkExactlyOneOf(
  values: readonly unknown[],
  path: string,
  message: string,
): Issue[] {
  const count = values.filter((value) => value !== undefined).length;
  return count === 1 ? [] : [createError('schema.exactly_one_of', path, message)];
}
