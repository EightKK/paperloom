import { ref, watch, type Ref } from 'vue';
import { parseSavedSelection } from './form-selection.js';
import type { FileIndex } from './forms/file-index.js';

/**
 * 並べて表示する帳票（帳票定義のパス）。置き場ごとに覚えておき、開き直したときに同じ帳票を並べる。
 *
 * 置き場（storageKey）は開いたフォルダで変わるので、usePersistedRef のように作ったときに読むのではなく、
 * 置き場の索引が切り替わったときに読む。
 *
 * 置き場にないパスも、選択に残したままにする（表示するときに selectedEntriesOf が飛ばす）。書きかけの JSON を
 * 保存すると、その帳票は直すまで索引から消えるので、選択からも消すと、直しても表示に戻らない。
 *
 * @param storageKey 今の置き場の選択を覚えておく localStorage の名前
 * @param index 置き場の索引。置き場の名前（storageKey）と同時に切り替わる
 */
export function useSavedSelection(
  storageKey: () => string,
  index: Readonly<Ref<FileIndex | undefined>>,
): Ref<string[]> {
  const selectedPaths = ref<string[]>([]);
  /** selectedPaths がどの置き場の選択か。別の置き場の選択を上書きしないよう、保存先はこれで決める。 */
  let loadedKey: string | undefined;
  watch(
    index,
    (current) => {
      const key = storageKey();
      if (current === undefined || key === loadedKey) return;
      loadedKey = key;
      selectedPaths.value = parseSavedSelection(localStorage.getItem(key));
    },
    // 置き場を開いた側は、索引が切り替わったすぐ後に選択を決める（App.vue の openLocal）。後で読むと上書きする。
    { flush: 'sync' },
  );
  watch(
    selectedPaths,
    (paths) => {
      if (loadedKey !== undefined) localStorage.setItem(loadedKey, JSON.stringify(paths));
    },
    // 後で書くと、選んだすぐ後に置き場が切り替わったとき、選んだ内容を書かないまま失う。
    { flush: 'sync' },
  );
  return selectedPaths;
}
