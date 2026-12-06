import { createError } from '../issue.js';
import { findDuplicates } from '../find-duplicates.js';
import type { DefinitionRule } from './definition-rule.js';

/**
 * 部品の id が帳票の中で重ならないことを確かめる。id は診断結果やレビューで部品を指す名前なので、
 * 重なると指す部品が決まらない。2つ目以降の部品を知らせる。id を書いていない部品は比べない。
 */
export const duplicateIdRule: DefinitionRule = (_definition, visits) => {
  const ids = visits.flatMap(({ component, path }) =>
    component.id === undefined ? [] : [{ id: component.id, path }],
  );
  return findDuplicates(ids, (entry) => entry.id).map(({ item }) =>
    createError('reference.duplicate_id', `${item.path}/id`, `id「${item.id}」が重複しています`),
  );
};
