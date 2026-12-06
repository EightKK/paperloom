// @vitest-environment happy-dom
import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { usePreviewSource } from '../src/use-preview-source.js';

/**
 * 帳票定義を読む先（開いたファイル・開発サーバのフォルダ）を切り替えると、索引を作り直す。
 * 以前は、続けて切り替えたときに前の索引が後から読み終わると、新しい読み先と古い索引を組み合わせていた。
 */
const definition = (id: string) => ({
  formatVersion: 1,
  id,
  version: 1,
  title: id,
  body: { type: 'box', children: [] },
});

/** 読み終わる時をテストで決められるファイル（画面で開いたファイルの代わり）。 */
function heldFile(name: string, json: unknown): { file: File; release: () => void } {
  let release: () => void = () => undefined;
  const held = new Promise<void>((resolve) => {
    release = resolve;
  });
  const file = {
    name,
    webkitRelativePath: '',
    text: async () => {
      await held;
      return JSON.stringify(json);
    },
  } as unknown as File;
  return { file, release };
}

function mountSource(): {
  state: ReturnType<typeof usePreviewSource>;
  unmount: () => void;
} {
  let state: ReturnType<typeof usePreviewSource> | undefined;
  const wrapper = mount(
    defineComponent({
      setup() {
        state = usePreviewSource();
        return () => h('div');
      },
    }),
  );
  if (state === undefined) throw new Error('usePreviewSource を呼べませんでした');
  return { state, unmount: () => wrapper.unmount() };
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('usePreviewSource', () => {
  it('後から開いたファイルが先に読み終わっても、前に開いたファイルの索引で上書きしない', async () => {
    // 開発サーバのない画面として動かす（一覧を求めても失敗する）。
    vi.stubGlobal('fetch', () => Promise.reject(new Error('開発サーバがありません')));
    const { state, unmount } = mountSource();
    await flushPromises();
    const older = heldFile('older-v1.json', definition('older'));
    const newer = heldFile('newer-v1.json', definition('newer'));
    const first = state.openFiles([older.file]);
    const second = state.openFiles([newer.file]);
    newer.release();
    await second;
    older.release();
    await first;
    expect(state.source.value?.files).toEqual(['newer-v1.json']);
    expect(state.index.value?.definitions.map((entry) => entry.id)).toEqual(['newer']);
    unmount();
  });

  it('読み終わった索引と読み先を、同じときに切り替える', async () => {
    vi.stubGlobal('fetch', () => Promise.reject(new Error('開発サーバがありません')));
    const { state, unmount } = mountSource();
    await flushPromises();
    const current = heldFile('current-v1.json', definition('current'));
    current.release();
    await state.openFiles([current.file]);
    const next = heldFile('next-v1.json', definition('next'));
    const opening = state.openFiles([next.file]);
    await flushPromises();
    // 読み終わるまでは、前の読み先と前の索引のまま（新しい読み先と古い索引を組み合わせない）。
    expect(state.source.value?.files).toEqual(['current-v1.json']);
    expect(state.index.value?.definitions.map((entry) => entry.id)).toEqual(['current']);
    next.release();
    await opening;
    expect(state.source.value?.files).toEqual(['next-v1.json']);
    expect(state.index.value?.definitions.map((entry) => entry.id)).toEqual(['next']);
    unmount();
  });
});
