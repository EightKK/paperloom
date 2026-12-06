import type { CatalogForm, CatalogVersion } from '../definition/catalog.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { createError, type Issue } from '../validation/issue.js';

/**
 * カタログに書いた帳票の id と版が、定義ファイルの中身と一致するかを確かめる。
 * 版を上げたのに定義の version を直し忘れる、といった誤りを見つける。
 *
 * @param path カタログの中の、その版のファイル名の場所（例：/forms/0/versions/1/file）
 */
export function checkDefinitionMatchesCatalog(
  form: CatalogForm,
  entry: CatalogVersion,
  definition: Pick<FormDefinition, 'id' | 'version'>,
  path: string,
): Issue[] {
  if (definition.id === form.id && definition.version === entry.version) {
    return [];
  }
  return [
    createError(
      'catalog.definition_mismatch',
      path,
      `カタログでは「${form.id}」の第${entry.version}版ですが、${entry.file} の中身は「${definition.id}」の第${definition.version}版です`,
    ),
  ];
}
