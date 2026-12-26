import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { effectScope, nextTick, shallowRef, type EffectScope } from 'vue';
import type { FileIndex } from '../src/forms/file-index.js';
import { NO_PART_USAGES } from '../src/forms/part-usages.js';
import { useSavedSelection } from '../src/use-saved-selection.js';

/** 並べて表示する帳票の選択。置き場ごとに覚え、ほかの置き場の選択と混ぜないことを確かめる。 */

let saved: Map<string, string>;
let scope: EffectScope;

beforeEach(() => {
  saved = new Map();
  vi.stubGlobal('localStorage', {
    getItem: (key: string) => saved.get(key) ?? null,
    setItem: (key: string, value: string) => saved.set(key, value),
  });
  scope = effectScope();
});
afterEach(() => {
  scope.stop();
  vi.unstubAllGlobals();
});

function indexOf(...paths: string[]): FileIndex {
  const definitions = paths.map((path) => ({
    path,
    id: path,
    version: 1,
    title: path,
    isVariant: false,
  }));
  return {
    ...{ definitions, parts: [], partUsages: NO_PART_USAGES },
    ...{ dataFiles: [], catalogs: [], unreadable: [] },
  };
}

function setup() {
  const index = shallowRef<FileIndex>();
  let key = '';
  const selection = scope.run(() => useSavedSelection(() => key, index))!;
  /** 置き場の索引を読み終わった（置き場の名前と索引は同時に切り替わる）。 */
  const load = async (name: string, ...paths: string[]) => {
    key = name;
    index.value = indexOf(...paths);
    await nextTick();
  };
  return { selection, load };
}

describe('選んだ帳票の保存', () => {
  it('置き場を開いたら保存した選択を読み、選び直したら書く', async () => {
    saved.set('folder', '["b.json"]');
    const { selection, load } = setup();
    await load('folder', 'a.json', 'b.json');
    expect(selection.value).toEqual(['b.json']);
    selection.value = ['a.json'];
    await nextTick();
    expect(saved.get('folder')).toBe('["a.json"]');
  });

  it('書きかけの保存で帳票定義が読めなくなっても、選択を残す', async () => {
    const { selection, load } = setup();
    await load('folder', 'a.json', 'b.json');
    selection.value = ['a.json'];
    await load('folder', 'b.json');
    expect(selection.value).toEqual(['a.json']);
    expect(saved.get('folder')).toBe('["a.json"]');
    await load('folder', 'a.json', 'b.json');
    expect(selection.value).toEqual(['a.json']);
  });

  it('別の置き場を開いて戻っても、前の置き場の選択を消さず、混ぜない', async () => {
    const { selection, load } = setup();
    await load('folder', 'a.json', 'b.json');
    selection.value = ['a.json'];
    await load('files', 'b.json');
    expect(selection.value).toEqual([]);
    selection.value = ['b.json'];
    await nextTick();
    expect(saved.get('folder')).toBe('["a.json"]');

    await load('folder', 'a.json', 'b.json');
    expect(selection.value).toEqual(['a.json']);
    expect(saved.get('files')).toBe('["b.json"]');
  });

  it('索引を読み終わったすぐ後に選び直しても、保存した選択で上書きしない', async () => {
    const { selection, load } = setup();
    const loading = load('files', 'a.json', 'b.json');
    selection.value = ['a.json', 'b.json'];
    await loading;
    expect(selection.value).toEqual(['a.json', 'b.json']);
  });
});
