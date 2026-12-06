import { validateDefinition, type FormDefinition, type Issue } from '../src/index.js';

/**
 * core のテストで共通に使う補助関数。
 * fixtures.ts は vue のテストからも読むので、core のソースを読み込まない帳票定義のデータだけにし、関数はここに置く
 * （fixtures.ts から core のソースを読むと、vue の型検査が core のソースまでたどってしまう）。
 */

/**
 * 帳票定義を検証し、型の付いた定義を返す。テストの前提にする定義なので、誤りがあれば検証結果を載せて例外にする。
 */
export function validDefinitionOf(input: unknown): FormDefinition {
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

/** 検証結果を「code path」の文字列にする。並びはそのままなので、順も比べられる。 */
export function issueSummaryOf(issues: readonly Pick<Issue, 'code' | 'path'>[]): string[] {
  return issues.map((issue) => `${issue.code} ${issue.path}`);
}
