import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { effectScope, nextTick, type EffectScope } from 'vue';
import {
  parseSavedSelection,
  restoreSelection,
  selectedEntriesOf,
  toggleSelection,
} from '../src/form-selection.js';
import type { DefinitionEntry } from '../src/forms/file-index.js';
import { usePersistedRef } from '../src/use-persisted-ref.js';
import { DEFAULT_ZOOM, parseSavedZoom, ZOOM_RANGE } from '../src/zoom.js';

/**
 * 次に開いたときのために覚えておく設定（拡大率・選んだ帳票）。保存した値は古い版のツールが書いたものや、
 * 手で書き換えたものかもしれないので、読めない値や範囲の外の値は既定の値にする。
 */

describe('parseSavedZoom', () => {
  it('保存した拡大率を読む', () => {
    expect(parseSavedZoom('0.8')).toBe(0.8);
    expect(parseSavedZoom(String(ZOOM_RANGE.min))).toBe(ZOOM_RANGE.min);
    expect(parseSavedZoom(String(ZOOM_RANGE.max))).toBe(ZOOM_RANGE.max);
  });

  it('保存していない・読めない値は、はじめの拡大率にする', () => {
    expect(parseSavedZoom(null)).toBe(DEFAULT_ZOOM);
    expect(parseSavedZoom('abc')).toBe(DEFAULT_ZOOM);
    expect(parseSavedZoom('')).toBe(DEFAULT_ZOOM);
  });

  it('拡大の操作で選べる範囲の外なら、はじめの拡大率にする', () => {
    expect(parseSavedZoom('0')).toBe(DEFAULT_ZOOM);
    expect(parseSavedZoom('-1')).toBe(DEFAULT_ZOOM);
    expect(parseSavedZoom('0.1')).toBe(DEFAULT_ZOOM);
    expect(parseSavedZoom('3')).toBe(DEFAULT_ZOOM);
  });
});

describe('parseSavedSelection', () => {
  it('保存したパスの配列を読み、文字列でないものは除く', () => {
    expect(parseSavedSelection('["a.json","b.json"]')).toEqual(['a.json', 'b.json']);
    expect(parseSavedSelection('["a.json",1,null]')).toEqual(['a.json']);
  });

  it('保存していない・読めない値は、何も選ばない', () => {
    expect(parseSavedSelection(null)).toEqual([]);
    expect(parseSavedSelection('{')).toEqual([]);
    expect(parseSavedSelection('{"a":1}')).toEqual([]);
  });
});

describe('restoreSelection', () => {
  const known = ['a.json', 'b.json', 'c.json'];

  it('何も選んでいなければ、保存しておいた帳票を選ぶ', () => {
    expect(restoreSelection([], ['c.json', 'a.json'], known)).toEqual(['c.json', 'a.json']);
  });

  it('選んでいる帳票があれば、保存しておいた帳票より優先する', () => {
    expect(restoreSelection(['b.json'], ['a.json'], known)).toEqual(['b.json']);
  });

  it('置き場にない帳票は外す', () => {
    expect(restoreSelection(['b.json', 'gone.json'], [], known)).toEqual(['b.json']);
    expect(restoreSelection([], ['gone.json'], known)).toEqual([]);
  });
});

describe('toggleSelection', () => {
  it('選んでいなければ最後に加え、選んでいれば外す', () => {
    expect(toggleSelection(['a.json'], 'b.json')).toEqual(['a.json', 'b.json']);
    expect(toggleSelection(['a.json', 'b.json'], 'a.json')).toEqual(['b.json']);
  });
});

describe('selectedEntriesOf', () => {
  const entry = (path: string): DefinitionEntry => ({
    path,
    id: path,
    version: 1,
    title: path,
    isVariant: false,
  });

  it('選んだ順に並べ、置き場にないパスは飛ばす', () => {
    const definitions = [entry('a.json'), entry('b.json')];
    expect(selectedEntriesOf(['b.json', 'gone.json', 'a.json'], definitions)).toEqual([
      entry('b.json'),
      entry('a.json'),
    ]);
  });
});

describe('usePersistedRef', () => {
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

  it('保存した値を parse で読み、変えたら書く', async () => {
    saved.set('zoom', '0.8');
    const zoom = scope.run(() => usePersistedRef('zoom', parseSavedZoom))!;
    expect(zoom.value).toBe(0.8);
    zoom.value = 1.2;
    await nextTick();
    expect(saved.get('zoom')).toBe('1.2');
  });

  it('保存していなければ parse の既定の値にし、変えるまでは書かない', async () => {
    const zoom = scope.run(() => usePersistedRef('zoom', parseSavedZoom))!;
    expect(zoom.value).toBe(DEFAULT_ZOOM);
    await nextTick();
    expect(saved.has('zoom')).toBe(false);
  });

  it('保存する文字列の作り方を指定できる', async () => {
    const paths = scope.run(() =>
      usePersistedRef('paths', parseSavedSelection, (value) => JSON.stringify(value)),
    )!;
    paths.value = ['a.json'];
    await nextTick();
    expect(saved.get('paths')).toBe('["a.json"]');
  });
});
