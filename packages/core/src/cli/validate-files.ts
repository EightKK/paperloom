import { lintDefinition, type LintOptions } from '../tools/lint-definition.js';
import { resolveDefinition } from '../validation/resolve-definition.js';
import { validateRecords } from '../validation/validate-data.js';
import type { FileIssues } from './format-issue-report.js';
import { fileDefinitionLoader, readJson } from './read-json.js';

/**
 * 帳票定義と、あれば印字データを検証する。派生定義なら、基の定義を読み込んで重ねてから検証する。
 * lint を渡すと、帳票定義の点検（lint.*）の結果も帳票定義の結果に加える。
 */
export async function validateFiles(
  definitionFile: string,
  dataFile: string | undefined,
  lint?: LintOptions,
): Promise<FileIssues[]> {
  const definitionInput = await readJson(definitionFile);
  if (!definitionInput.ok) {
    return [{ file: definitionFile, issues: [definitionInput.issue] }];
  }
  const definition = await resolveDefinition(
    definitionInput.value,
    fileDefinitionLoader(definitionFile),
  );
  const lintIssues =
    definition.ok && lint !== undefined ? lintDefinition(definition.value, lint) : [];
  const reports: FileIssues[] = [
    { file: definitionFile, issues: [...definition.issues, ...lintIssues] },
  ];
  if (dataFile === undefined) {
    return reports;
  }
  if (!definition.ok) {
    return [
      ...reports,
      { file: dataFile, issues: [], skipped: '帳票定義にエラーがあるため検証していません' },
    ];
  }
  const dataInput = await readJson(dataFile);
  const dataIssues = dataInput.ok
    ? validateRecords(definition.value, dataInput.value).issues
    : [dataInput.issue];
  return [...reports, { file: dataFile, issues: dataIssues }];
}
