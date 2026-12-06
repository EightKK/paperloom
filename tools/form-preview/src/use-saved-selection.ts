import { ref, watch, type Ref } from 'vue';
import { parseSavedSelection, restoreSelection } from './form-selection.js';
import type { FileIndex } from './forms/file-index.js';

/**
 * 並べて表示する帳票（帳票定義のパス）。置き場ごとに覚えておき、開き直したときに同じ帳票を並べる。
 *
 * 置き場（storageKey）は開いたフォルダで変わり、残す帳票は索引を読み終わるまで決まらないので、
 * usePersistedRef のように作ったときに読むのではなく、索引を読み終わるたびに読む。
 *
 * @param storageKey 今の置き場の選択を覚えておく localStorage の名前
 * @param index 置き場の索引。読み終わるたびに、置き場にない帳票を外す
 */
export function useSavedSelection(
  storageKey: () => string,
  index: Readonly<Ref<FileIndex | undefined>>,
): Ref<string[]> {
  const selectedPaths = ref<string[]>([]);
  watch(index, (current) => {
    if (current === undefined) return;
    const saved = parseSavedSelection(localStorage.getItem(storageKey()));
    const knownPaths = current.definitions.map((entry) => entry.path);
    selectedPaths.value = restoreSelection(selectedPaths.value, saved, knownPaths);
  });
  watch(selectedPaths, (paths) => localStorage.setItem(storageKey(), JSON.stringify(paths)));
  return selectedPaths;
}
