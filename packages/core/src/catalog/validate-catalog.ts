import {
  catalogSchema,
  type Catalog,
  type CatalogForm,
  type CatalogVersion,
} from '../definition/catalog.js';
import { findDuplicates } from '../validation/find-duplicates.js';
import { createError, hasErrors, type Issue, type ValidationResult } from '../validation/issue.js';
import { parseWithSchema } from '../validation/schema-issues.js';

/**
 * 帳票の一覧（カタログ）を検証する。
 *
 * @example
 * const result = validateCatalog(JSON.parse(text));
 * if (result.ok) showForms(result.value.forms);
 */
export function validateCatalog(input: unknown): ValidationResult<Catalog> {
  const parsed = parseWithSchema(catalogSchema, input, 'schema.invalid');
  if (!parsed.ok) {
    return parsed;
  }
  const catalog = parsed.value;
  const issues = [
    ...checkDuplicateForms(catalog),
    ...catalog.forms.flatMap((form, index) => checkVersions(form, `/forms/${index}`)),
    ...catalog.forms.flatMap((form, index) => checkDatasets(form, `/forms/${index}`)),
  ];
  return hasErrors(issues) ? { ok: false, issues } : { ok: true, value: catalog, issues };
}

/** 業務で使う版（publishedVersion）の情報を返す。 */
export function findPublishedVersion(form: CatalogForm): CatalogVersion | undefined {
  return form.versions.find((entry) => entry.version === form.publishedVersion);
}

function checkDuplicateForms(catalog: Catalog): Issue[] {
  return findDuplicates(catalog.forms, (form) => form.id).map(({ item, index }) =>
    createError(
      'catalog.duplicate_form',
      `/forms/${index}/id`,
      `帳票「${item.id}」が重複しています`,
    ),
  );
}

function checkVersions(form: CatalogForm, path: string): Issue[] {
  const duplicates = findDuplicates(form.versions, (entry) => entry.version).map(
    ({ item, index }) =>
      createError(
        'catalog.duplicate_version',
        `${path}/versions/${index}/version`,
        `帳票「${form.id}」の版 ${item.version} が重複しています`,
      ),
  );
  const published =
    findPublishedVersion(form) === undefined
      ? [
          createError(
            'catalog.published_version_missing',
            `${path}/publishedVersion`,
            `帳票「${form.id}」の公開版 ${form.publishedVersion} が versions にありません`,
          ),
        ]
      : [];
  return [...duplicates, ...published];
}

/** 試し刷り用の印字データの id は、選ぶときと描画を突き合わせるときの名前になるので、帳票の中で重ならないようにする。 */
function checkDatasets(form: CatalogForm, path: string): Issue[] {
  return findDuplicates(form.datasets ?? [], (dataset) => dataset.id).map(({ item, index }) =>
    createError(
      'catalog.duplicate_dataset',
      `${path}/datasets/${index}/id`,
      `帳票「${form.id}」の印字データ「${item.id}」が重複しています`,
    ),
  );
}
