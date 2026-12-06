import { shallowRef, watch, type ShallowRef } from 'vue';

/**
 * 次に開いたときのために localStorage に覚えておく値。はじめに保存した値を parse で読み、変わるたびに書く。
 * 保存した値は古い版のツールが書いたものや、手で書き換えたものかもしれないので、parse が確かめ、
 * 使えない値なら既定の値を返す（pane-width.ts の parseSavedWidth、zoom.ts の parseSavedZoom）。
 *
 * @param key localStorage の名前
 * @param parse 保存した文字列（なければ null）を値にする
 * @param serialize 値を保存する文字列にする
 * @example const zoom = usePersistedRef('paperloom-preview:zoom', parseSavedZoom);
 */
export function usePersistedRef<T>(
  key: string,
  parse: (saved: string | null) => T,
  serialize: (value: T) => string = String,
): ShallowRef<T> {
  const value = shallowRef(parse(localStorage.getItem(key)));
  watch(value, (current) => localStorage.setItem(key, serialize(current)));
  return value;
}
