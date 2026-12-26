// @vitest-environment happy-dom
import { mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import FileList from '../src/components/FileList.vue';
import { readFileIndex } from '../src/forms/file-index.js';
import { loadPreview } from '../src/forms/load-preview.js';
import type { FileSource } from '../src/sources/file-source.js';

/** 共通部品の一覧と、使っている帳票定義。 */

const partOf = (id: string, children: object[] = []) => ({
  ...{ formatVersion: 1, kind: 'part', id, version: 1, title: `${id}の欄` },
  body: { type: 'box', widthMm: 40, heightMm: 10, children },
});
const useOf = (id: string, file: string, version = 1) => ({
  ...{ type: 'part', id, file, version, xMm: 0, yMm: 0 },
});
const formOf = (id: string, ...children: object[]) => ({
  ...{ formatVersion: 1, id, version: 1, title: `${id}の納品書` },
  paper: { widthMm: 100, heightMm: 50, marginMm: 0 },
  pagination: { mode: 'single' },
  inputs: {},
  body: { type: 'box', children },
});

const FILES: Readonly<Record<string, unknown>> = {
  'forms/a.json': formOf('a', useOf('head', './parts/header.json')),
  'forms/b.json': formOf('b', useOf('to', 'parts/address.json')),
  'forms/broken.json': formOf('broken', useOf('to', 'parts/address.json', 2)),
  'forms/en/a.json': {
    ...{ formatVersion: 1, id: 'aEn', version: 1, title: 'A', extends: './base/a.json' },
  },
  'forms/en/base/a.json': formOf('base', useOf('to', 'parts/unused.json')),
  'forms/parts/address.json': partOf('address'),
  'forms/parts/header.json': partOf('header', [useOf('to', 'address.json')]),
  'forms/parts/unused.json': partOf('unused'),
};

const source: FileSource = {
  name: '/forms',
  isLive: false,
  files: Object.keys(FILES),
  readJson: async (path) => structuredClone(FILES[path]),
  assetUrl: () => undefined,
  dispose: () => undefined,
};

describe('共通部品の使用先', () => {
  it('共通部品を帳票定義と分け、共通部品の中で使っているものも使用先に含める', async () => {
    const index = await readFileIndex(source);
    expect(index.definitions.map(({ path }) => path)).not.toContain('forms/parts/address.json');
    expect(index.parts.map(({ id }) => id)).toEqual(['address', 'header', 'unused']);
    const usages = index.partUsages.usages.map(({ file, forms }) => [
      file,
      forms.map(({ form, places }) => [form.id, places.map(({ id }) => id)]),
    ]);
    expect(usages).toEqual([
      [
        'forms/parts/address.json',
        [
          ['a', ['head_to']],
          ['b', ['to']],
        ],
      ],
      ['forms/parts/header.json', [['a', ['head']]]],
    ]);
    expect(index.partUsages.undetermined.map(({ path }) => path)).toEqual([
      'forms/broken.json',
      'forms/en/a.json',
      'forms/en/base/a.json',
    ]);
  });

  it('一覧に、共通部品ごとの使用先と、使用先が分からない帳票定義を表示する', async () => {
    const index = await readFileIndex(source);
    const wrapper = mount(FileList, { props: { index, selectedPaths: [] } });
    const [address, , unused] = wrapper.findAll('.part-list__item');
    expect(address!.text()).toContain('2 件の帳票定義で使用');
    expect(address!.text()).toContain('aの納品書');
    expect(unused!.text()).toContain('この共通部品を使う帳票はありません');
    expect(wrapper.text()).toContain('含めていません：forms/broken.json');
    wrapper.unmount();
  });

  it('プレビューに、組み込んだ共通部品を渡す', async () => {
    const preview = await loadPreview(source, 'forms/a.json', { kind: 'sample', style: 'label' });
    expect(preview.parts.map(({ id, file }) => [id, file])).toEqual([
      ['head', 'parts/header.json'],
      ['head_to', 'parts/address.json'],
    ]);
  });
});
