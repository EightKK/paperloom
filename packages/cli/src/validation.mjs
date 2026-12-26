// 帳票の一覧の検証。validate と verify が使う。
import { formatIssueReport, reportsWithProblems, validateCatalogFiles } from '@paperloom/core/cli';
import { loadDefinition } from './lib/form-tests.mjs';
import { relativePath } from './report.mjs';

/** @typedef {import('@paperloom/core/cli').FileIssues} FileIssues */
/** @typedef {import('./checks.mjs').CheckResult} CheckResult */

/**
 * @param {FileIssues} report 1つのファイルの検証の結果
 * @returns {boolean} エラーがあるか、検証していないか
 * @example hasErrors({ file: 'a.json', issues: [] }) // false
 */
export function hasErrors({ issues, skipped }) {
  return skipped !== undefined || issues.some(({ severity }) => severity === 'error');
}

/**
 * 検証の結果を、検査の結果の形にする。
 *
 * @param {readonly FileIssues[]} reports ファイルごとの検証の結果
 * @param {string} directory 結果に書く相対パスの起点
 * @returns {CheckResult[]}
 * @example validationResults(await validateCatalogFiles(catalog), directory)
 */
export function validationResults(reports, directory) {
  return reports.map((report) => {
    const { file, issues, skipped } = report;
    const name = relativePath(directory, file);
    if (skipped !== undefined) return { name, status: 'notRun', reason: skipped };
    const [problem] = reportsWithProblems([report]);
    // 1つのファイルの分だけを出すので、最後の合計は除く。
    const details =
      problem === undefined
        ? []
        : formatIssueReport([problem]).split('\n\n')[0]?.split('\n').slice(1);
    return {
      name,
      status: hasErrors(report) ? 'failed' : 'passed',
      ...(issues.length === 0 ? {} : { details: (details ?? []).map((line) => line.trim()) }),
    };
  });
}

/**
 * 帳票の一覧を検証し、誤りがあって描かない組とその理由も返す。
 *
 * @param {{ catalog: string, directory: string }} settings 帳票の一覧と、結果に書く相対パスの起点
 * @param {readonly import('./lib/form-cases.mjs').CompareCase[]} cases 描く組
 * @returns {Promise<{ results: CheckResult[], blocked: Map<string, string> }>}
 * @example const { results, blocked } = await validateForms(settings, cases)
 */
export async function validateForms({ catalog, directory }, cases) {
  const reports = await validateCatalogFiles(catalog);
  /** @type {Map<string, string>} */
  const blocked = new Map();
  for (const { name, form, version, definition, data } of cases) {
    // 印字データの結果は、版ごとに「<ファイル>（<帳票の id> 第N版で検証）」という名前になる。
    const names = [definition, `${data}（${form} 第${version}版で検証）`, data];
    const isInvalid = reports.some((report) => names.includes(report.file) && hasErrors(report));
    if (isInvalid) blocked.set(name, '帳票定義か印字データにエラーがあります');
    // 一覧と中身の版が違うと、検証は一覧の誤りとして出る。違う版の名前で描かない。
    else if ((await loadDefinition(definition)).version !== version) {
      blocked.set(name, '帳票の一覧の版と、帳票定義の版が違います');
    }
  }
  return { results: validationResults(reports, directory), blocked };
}
