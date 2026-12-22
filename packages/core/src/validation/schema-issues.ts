import { z } from 'zod';
import { createError, toJsonPointer, type Issue, type IssueCode } from './issue.js';

/**
 * zod の検証を行い、結果を Issue の形にそろえる。
 * メッセージは zod の日本語ロケールを、その検証の呼び出しだけに使う（利用側の zod の設定は変えない）。
 */

const japaneseLocale = z.locales.ja();

/** 書かれていた値を説明に入れるときの、文字の長さの上限（Java の検証と同じ）。 */
const MAX_DESCRIBED_LENGTH = 30;

type ZodIssue = z.core.$ZodIssue;

export type SchemaParseResult<T> =
  | { readonly ok: true; readonly value: T }
  | { readonly ok: false; readonly issues: readonly Issue[] };

export function parseWithSchema<T>(
  schema: z.ZodType<T>,
  input: unknown,
  code: IssueCode,
): SchemaParseResult<T> {
  // reportInput：union に合わなかったとき、書かれていた値をメッセージで示すため。
  const result = schema.safeParse(input, {
    error: japaneseLocale.localeError,
    reportInput: true,
  });
  if (result.success) {
    return { ok: true, value: result.data };
  }
  return {
    ok: false,
    issues: onePerValue(result.error.issues).flatMap((issue) => toIssues(issue, code, [])),
  };
}

/** 1つの値の型・範囲・長さ・書き方についての問題の種類。 */
const VALUE_ISSUES: readonly ZodIssue['code'][] = [
  'invalid_type',
  'too_small',
  'too_big',
  'invalid_format',
  'not_multiple_of',
];

/**
 * 1つの値が2つの制約に合わない（0 より大きい・10 以上の両方など）とき、問題を1件にする。Java の検証と件数をそろえ、
 * 1か所の書き誤りを何度も知らせないため。型の誤りがあればそれを残し、なければ後の（値の種類ごとに加えた、
 * より狭い）制約のものを残す。
 */
function onePerValue(issues: readonly ZodIssue[]): ZodIssue[] {
  const kept = new Map<string, ZodIssue>();
  for (const issue of issues) {
    if (!VALUE_ISSUES.includes(issue.code)) continue;
    const pointer = toJsonPointer(issue.path);
    if (kept.get(pointer)?.code !== 'invalid_type') kept.set(pointer, issue);
  }
  return issues.filter(
    (issue) => !VALUE_ISSUES.includes(issue.code) || kept.get(toJsonPointer(issue.path)) === issue,
  );
}

function toIssues(issue: ZodIssue, code: IssueCode, basePath: readonly PropertyKey[]): Issue[] {
  const path = [...basePath, ...issue.path];
  if (issue.code === 'invalid_union' && issue.errors.length > 0) {
    return unionIssues(issue.errors, issue.input, code, path);
  }
  return [createError(code, toJsonPointer(path), describeIssue(issue))];
}

/**
 * union（いくつかの形のどれか）に合わなかったときの問題。zod は union の場所に「無効な入力」とだけ返すので、
 * Java の検証（SchemaValidator.checkUnion）と同じく、値の型に合わない形を除いた残りのうち、
 * 問題の最も少ない形（同じ数なら先に書いた形）の問題を返す。場所とコードが Java と同じになる。
 * 残る形がなければ使える型を、決まった値（literal）だけなら使える値を、1件で知らせる。
 */
function unionIssues(
  errorsOfBranches: readonly (readonly ZodIssue[])[],
  input: unknown,
  code: IssueCode,
  path: readonly PropertyKey[],
): Issue[] {
  const branches = errorsOfBranches.map(onePerValue);
  const candidates = branches.filter((errors) => !isRootIssue(errors, 'invalid_type'));
  if (candidates.length === 0) {
    return [createError(code, toJsonPointer(path), describeTypeMismatch(branches, input))];
  }
  if (candidates.every((errors) => isRootIssue(errors, 'invalid_value'))) {
    return [createError(code, toJsonPointer(path), describeValueMismatch(candidates, input))];
  }
  return candidates
    .map((errors) => errors.flatMap((error) => toIssues(error, code, path)))
    .reduce((best, issues) => (issues.length < best.length ? issues : best));
}

/** 形の問題が、値そのものについての1件（型が違う・決まった値でない）だけか。 */
function isRootIssue(errors: readonly ZodIssue[], code: ZodIssue['code']): boolean {
  const [first] = errors;
  return errors.length === 1 && first?.code === code && first.path.length === 0;
}

const TYPE_NAMES: Readonly<Record<string, string>> = {
  string: '文字列',
  number: '数値',
  int: '整数',
  boolean: 'true か false',
  object: 'オブジェクト（{ }）',
  record: 'オブジェクト（{ }）',
  array: '配列（[ ]）',
  null: 'null',
};

function describeTypeMismatch(branches: readonly (readonly ZodIssue[])[], input: unknown): string {
  const expected = branches.flatMap((errors) =>
    errors.flatMap((error) => (error.code === 'invalid_type' ? [error.expected] : [])),
  );
  const names = [...new Set(expected.map((type) => TYPE_NAMES[type] ?? type))].join('・');
  return `次の型のどれかにしてください：${names}（${describeValue(input)}）`;
}

function describeValueMismatch(branches: readonly (readonly ZodIssue[])[], input: unknown): string {
  const values = branches.flatMap((errors) =>
    errors.flatMap((error) => (error.code === 'invalid_value' ? error.values : [])),
  );
  return `次のどれかにしてください：${values.map(String).join('・')}（${describeValue(input)}）`;
}

/** 書かれていた値の説明。メッセージの括弧の中に書く。 */
function describeValue(input: unknown): string {
  if (input === undefined) return '何も書かれていません';
  if (input === null) return 'null が書かれています';
  if (typeof input === 'string') {
    const text =
      [...input].length > MAX_DESCRIBED_LENGTH
        ? `${[...input].slice(0, MAX_DESCRIBED_LENGTH).join('')}…`
        : input;
    return `文字列「${text}」が書かれています`;
  }
  if (typeof input === 'number') return `数値 ${input} が書かれています`;
  if (typeof input === 'boolean') return `真偽値 ${input} が書かれています`;
  return Array.isArray(input) ? '配列が書かれています' : 'オブジェクトが書かれています';
}

/** zod の汎用メッセージでは直し方が分かりにくいものだけ、独自の文言にする。 */
function describeIssue(issue: ZodIssue): string {
  if (issue.code === 'invalid_union' && 'discriminator' in issue && issue.discriminator) {
    const options = 'options' in issue && Array.isArray(issue.options) ? issue.options : [];
    return `${String(issue.discriminator)} には ${options.join('、')} のいずれかを指定してください`;
  }
  if (issue.code === 'unrecognized_keys') {
    return `仕様にない項目です：${issue.keys.join('、')}`;
  }
  return issue.message;
}
