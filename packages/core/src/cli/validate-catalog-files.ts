import { dirname, resolve } from 'node:path';
import { checkDefinitionMatchesCatalog } from '../catalog/check-definition-matches.js';
import { validateCatalog } from '../catalog/validate-catalog.js';
import type { Catalog } from '../definition/catalog.js';
import type { FormDefinition } from '../definition/form-definition.js';
import type { Issue } from '../validation/issue.js';
import { lintDefinition, type LintOptions } from '../tools/lint-definition.js';
import { resolveDefinition } from '../validation/resolve-definition.js';
import { validateRecords } from '../validation/validate-data.js';
import type { FileIssues } from './format-issue-report.js';
import { fileDefinitionLoader, readJson } from './read-json.js';

/**
 * カタログと、そこに書かれたすべてのファイルを検証する。
 * 1. カタログ自体の形と、公開版・重複
 * 2. 各版の帳票定義と、定義の id・版がカタログと一致するか
 * 3. 各印字データ（datasets）を、その帳票のすべての版で検証
 */
export async function validateCatalogFiles(
  catalogFile: string,
  lint?: LintOptions,
): Promise<FileIssues[]> {
  const input = await readJson(catalogFile);
  if (!input.ok) {
    return [{ file: catalogFile, issues: [input.issue] }];
  }
  const catalog = validateCatalog(input.value);
  if (!catalog.ok) {
    return [{ file: catalogFile, issues: catalog.issues }];
  }
  const base = dirname(catalogFile);
  const forms = await Promise.all(
    catalog.value.forms.map((_form, index) => validateForm(catalog.value, index, base, lint)),
  );
  const matchIssues = forms.flatMap((form) => form.matchIssues);
  return [
    { file: catalogFile, issues: [...catalog.issues, ...matchIssues] },
    ...forms.flatMap((form) => form.reports),
  ];
}

interface FormResult {
  readonly reports: FileIssues[];
  readonly matchIssues: Issue[];
}

async function validateForm(
  catalog: Catalog,
  formIndex: number,
  base: string,
  lint: LintOptions | undefined,
): Promise<FormResult> {
  const form = catalog.forms[formIndex];
  if (form === undefined) return { reports: [], matchIssues: [] };
  const reports: FileIssues[] = [];
  const matchIssues: Issue[] = [];
  const definitions: { version: number; definition: FormDefinition }[] = [];
  for (const [versionIndex, entry] of form.versions.entries()) {
    const file = resolve(base, entry.file);
    const input = await readJson(file);
    const result = input.ok
      ? await resolveDefinition(input.value, fileDefinitionLoader(file))
      : undefined;
    const lintIssues =
      result?.ok === true && lint !== undefined ? lintDefinition(result.value, lint) : [];
    reports.push({
      file,
      issues: [...(result?.issues ?? (input.ok ? [] : [input.issue])), ...lintIssues],
    });
    if (result?.ok !== true) continue;
    const path = `/forms/${formIndex}/versions/${versionIndex}/file`;
    matchIssues.push(...checkDefinitionMatchesCatalog(form, entry, result.value, path));
    definitions.push({ version: entry.version, definition: result.value });
  }
  for (const dataset of form.datasets ?? []) {
    reports.push(...(await validateDataset(resolve(base, dataset.file), form.id, definitions)));
  }
  return { reports, matchIssues };
}

async function validateDataset(
  file: string,
  formId: string,
  definitions: readonly { version: number; definition: FormDefinition }[],
): Promise<FileIssues[]> {
  const input = await readJson(file);
  if (!input.ok) {
    return [{ file, issues: [input.issue] }];
  }
  return definitions.map(({ version, definition }) => ({
    file: `${file}（${formId} 第${version}版で検証）`,
    issues: validateRecords(definition, input.value).issues,
  }));
}
