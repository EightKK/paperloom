import {
  listPartUsages,
  resolveDefinition,
  type FormWithParts,
  type PartUsage,
} from '@paperloom/core';
import { directoryOf, joinPath } from '../sources/relative-path.js';
import type { DefinitionEntry, ReadResult } from './file-index.js';

/** 共通部品ごとの、使っている帳票定義。 */
export interface PartUsages {
  readonly usages: readonly PartUsage<DefinitionEntry>[];
  /** 誤りがあり、使っている共通部品が分からない帳票定義。 */
  readonly undetermined: readonly DefinitionEntry[];
}

export const NO_PART_USAGES: PartUsages = { usages: [], undetermined: [] };

/**
 * 置き場のすべての帳票定義に共通部品を組み込み、使用先をまとめる。別の共通部品や、派生定義の基の定義の中で
 * 使っているものも、帳票の描画と同じ処理でたどれるようにする。
 *
 * @param definitions 置き場の帳票定義
 * @param files 置き場の読み終わった JSON。帳票定義ごとに読み直さないように、共通部品と基の定義もここから読む
 */
export async function readPartUsages(
  definitions: readonly DefinitionEntry[],
  files: readonly ReadResult[],
): Promise<PartUsages> {
  const jsonOf = new Map(files.map(({ path, json }) => [path, json]));
  const forms: FormWithParts<DefinitionEntry>[] = [];
  const undetermined: DefinitionEntry[] = [];
  for (const entry of definitions) {
    const result = await resolveDefinition(jsonOf.get(entry.path), async (reference) => {
      const json = jsonOf.get(joinPath(directoryOf(entry.path), reference) ?? '');
      if (json === undefined) throw new Error('ファイルがありません');
      return json;
    });
    if (result.ok) forms.push({ form: entry, file: entry.path, parts: result.parts });
    else undetermined.push(entry);
  }
  return { usages: listPartUsages(forms), undetermined };
}
