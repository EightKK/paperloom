import { lintDefinition, type LintOptions } from '../tools/lint-definition.js';
import { validateRecords } from '../validation/validate-data.js';
import { SKIPPED_BY_DEFINITION_ERROR, type FileIssues } from './format-issue-report.js';
import { loadDefinitionFile, readJson } from './read-json.js';

/**
 * 帳票定義と、あれば印字データを検証する。派生定義なら、基の定義を読み込んで重ねてから検証する。
 * lint を渡すと、帳票定義の点検（lint.*）の結果も帳票定義の結果に加える。
 */
export async function validateFiles(
  definitionFile: string,
  dataFile: string | undefined,
  lint?: LintOptions,
): Promise<FileIssues[]> {
  const definition = await loadDefinitionFile(definitionFile);
  if (!definition.isReadable) {
    // 読めない帳票定義では、印字データを検証しなかったことも知らせない（読めない理由だけを出す）。
    return [{ file: definitionFile, issues: definition.issues }];
  }
  const lintIssues =
    definition.ok && lint !== undefined ? lintDefinition(definition.value, lint) : [];
  const reports: FileIssues[] = [
    { file: definitionFile, issues: [...definition.issues, ...lintIssues] },
  ];
  if (dataFile === undefined) {
    return reports;
  }
  if (!definition.ok) {
    return [...reports, { file: dataFile, issues: [], skipped: SKIPPED_BY_DEFINITION_ERROR }];
  }
  const dataInput = await readJson(dataFile);
  const dataIssues = dataInput.ok
    ? validateRecords(definition.value, dataInput.value).issues
    : [dataInput.issue];
  return [...reports, { file: dataFile, issues: dataIssues }];
}
