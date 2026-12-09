// @vitest-environment happy-dom
import { flushPromises, mount } from '@vue/test-utils';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import type { FileSource } from '../src/sources/file-source.js';
import { connectServerSource } from '../src/sources/server-source.js';
import { usePreviewSource } from '../src/use-preview-source.js';

/**
 * 開発サーバの一覧を待っている間に画面でファイルを開くと、後から届いたサーバの結果で読み先を
 * サーバに戻していた（開いたファイルが突然消える）。頼んだ順に、新しい頼みだけを使うことを確かめる。
 */
vi.mock('../src/sources/server-source.js', () => ({ connectServerSource: vi.fn() }));

const definition = {
  formatVersion: 1,
  id: 'local',
  version: 1,
  title: 'local',
  body: { type: 'box', children: [] },
};

const localFile = {
  name: 'local-v1.json',
  webkitRelativePath: '',
  text: () => Promise.resolve(JSON.stringify(definition)),
} as unknown as File;

/** サーバの読み先の代わり。dispose が呼ばれたかを確かめる。 */
function fakeServer(): FileSource {
  return {
    name: 'server',
    isLive: true,
    files: ['server-v1.json'],
    readJson: () => Promise.resolve({ ...definition, id: 'server' }),
    assetUrl: () => undefined,
    dispose: vi.fn(),
  };
}

/** 結果を返す時をテストで決められる connectServerSource の1回分。 */
function heldConnection(): { release: (server: FileSource | undefined) => void } {
  let release: (server: FileSource | undefined) => void = () => undefined;
  const held = new Promise<FileSource | undefined>((resolve) => {
    release = resolve;
  });
  vi.mocked(connectServerSource).mockReturnValueOnce(held);
  return { release };
}

function mountSource(): { state: ReturnType<typeof usePreviewSource>; unmount: () => void } {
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
  vi.mocked(connectServerSource).mockReset();
});

describe('usePreviewSource の読み込みの順序', () => {
  it('サーバの一覧を待つ間にファイルを開いたら、後から届いたサーバの結果で読み先を戻さない', async () => {
    const connection = heldConnection();
    const { state, unmount } = mountSource();
    expect(state.isLoading.value).toBe(true);
    await state.openFiles([localFile]);
    expect(state.source.value?.files).toEqual(['local-v1.json']);
    const server = fakeServer();
    connection.release(server);
    await flushPromises();
    expect(state.source.value?.files).toEqual(['local-v1.json']);
    expect(state.index.value?.definitions.map((entry) => entry.id)).toEqual(['local']);
    // 使わなかった読み先は片付け、サーバがあることと読み込みの終わりは表に出す。
    expect(server.dispose).toHaveBeenCalledTimes(1);
    expect(state.hasServer.value).toBe(true);
    expect(state.isLoading.value).toBe(false);
    unmount();
  });

  it('ファイルを開いた後にサーバを読み直したときは、サーバに切り替える', async () => {
    const first = heldConnection();
    const { state, unmount } = mountSource();
    first.release(undefined);
    await flushPromises();
    await state.openFiles([localFile]);
    const server = fakeServer();
    vi.mocked(connectServerSource).mockResolvedValueOnce(server);
    await state.connectServer();
    expect(state.source.value).toBe(server);
    expect(state.hasServer.value).toBe(true);
    unmount();
  });

  it('サーバを続けて読み直したら、前の読み込みの結果は使わずに片付ける', async () => {
    const older = heldConnection();
    const { state, unmount } = mountSource();
    const newer = heldConnection();
    const reloading = state.connectServer();
    const newerServer = fakeServer();
    newer.release(newerServer);
    await reloading;
    const olderServer = fakeServer();
    older.release(olderServer);
    await flushPromises();
    expect(state.source.value).toBe(newerServer);
    expect(olderServer.dispose).toHaveBeenCalledTimes(1);
    expect(newerServer.dispose).not.toHaveBeenCalled();
    expect(state.isLoading.value).toBe(false);
    unmount();
  });
});
