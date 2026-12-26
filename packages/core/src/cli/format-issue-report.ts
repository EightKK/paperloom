import type { Issue } from '../validation/issue.js';

export interface FileIssues {
  readonly file: string;
  readonly issues: readonly Issue[];
  /** 検証を行わなかった理由。 */
  readonly skipped?: string;
}

/** 帳票定義の誤りで、印字データを検証しなかった理由（skipped）。 */
export const SKIPPED_BY_DEFINITION_ERROR = '帳票定義にエラーがあるため検証していません';

/** 共通部品のファイルと一緒に指定した印字データを、検証しなかった理由（skipped）。 */
export const SKIPPED_FOR_PART =
  '共通部品だけでは検証できません。共通部品を使う帳票定義と一緒に指定してください';

/** 問題のあるファイル（検証を飛ばしたものを含む）だけを残す。--quiet で使う。 */
export function reportsWithProblems(reports: readonly FileIssues[]): FileIssues[] {
  return reports.filter((report) => report.issues.length > 0 || report.skipped !== undefined);
}

/**
 * 検証結果を、人が読みやすい文字にする。
 * 1件を1行にし、重要度・コード・場所・内容の順に並べる。最後に全体の件数を付ける。
 */
export function formatIssueReport(
  reports: readonly FileIssues[],
  totalFiles: number = reports.length,
): string {
  return [...reports.map(formatFile), summaryOf(reports, totalFiles)].join('\n\n');
}

function formatFile(report: FileIssues): string {
  if (report.skipped !== undefined) {
    return `${report.file}：${report.skipped}`;
  }
  if (report.issues.length === 0) {
    return `${report.file}：問題はありません`;
  }
  const { errors, warnings } = countOf(report.issues);
  const lines = report.issues.map(
    (issue) =>
      `  ${issue.severity === 'error' ? 'エラー' : '警告  '} ${issue.code}  ${placeOf(issue)}  ${issue.message}`,
  );
  return [`${report.file}：エラー ${errors} 件、警告 ${warnings} 件`, ...lines].join('\n');
}

/** 場所。部品の id が分かれば添える（例：/body/children/3（itemName））。共通部品の中の問題には、直すファイルも添える。 */
function placeOf(issue: Issue): string {
  const path = issue.path || '/';
  const place = issue.componentId === undefined ? path : `${path}（${issue.componentId}）`;
  const { source } = issue;
  return source === undefined ? place : `${place}［共通部品 ${source.file} の ${source.path}］`;
}

function summaryOf(reports: readonly FileIssues[], totalFiles: number): string {
  const { errors, warnings } = countOf(reports.flatMap((report) => report.issues));
  return `合計：${totalFiles} ファイルを検証、エラー ${errors} 件、警告 ${warnings} 件`;
}

function countOf(issues: readonly Issue[]): { errors: number; warnings: number } {
  const errors = issues.filter((issue) => issue.severity === 'error').length;
  return { errors, warnings: issues.length - errors };
}
