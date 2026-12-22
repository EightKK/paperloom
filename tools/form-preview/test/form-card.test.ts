// @vitest-environment happy-dom
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import FormCard from '../src/components/FormCard.vue';
import { buildFileIndex } from '../src/forms/file-index.js';
import { DEFAULT_OVERLAY_OPTIONS, type SelectedComponent } from '../src/overlay-options.js';
import type { FileSource } from '../src/sources/file-source.js';

/** 帳票定義1つ分のプレビュー。ファイルを保存し直したとき、前の描画の結果を残さないことを確かめる。 */

const PATH = 'label-v1.json';
const DATA = 'label-data.json';

const definitionAt = (xMm: number) => ({
  formatVersion: 1,
  id: 'label',
  version: 1,
  title: 'ラベル',
  paper: { widthMm: 60, heightMm: 40, marginMm: 0 },
  pagination: { mode: 'single' },
  inputs: { values: { code: { type: 'string' } } },
  body: {
    type: 'box',
    children: [{ type: 'text', field: 'code', xMm, yMm: 5, widthMm: 20, heightMm: 5 }],
  },
});

let files: Record<string, unknown>;
let wrapper: VueWrapper<InstanceType<typeof FormCard>>;

beforeEach(() => {
  vi.stubGlobal(
    'ResizeObserver',
    class {
      observe(): void {}
      unobserve(): void {}
      disconnect(): void {}
    },
  );
  files = { [PATH]: definitionAt(5), [DATA]: { values: { code: 'DATA-1' } } };
});
afterEach(() => {
  wrapper.unmount();
  vi.unstubAllGlobals();
});

/** 今の files を読む読み先と索引。ファイルを保存するたびに作り直す。 */
function sourceProps() {
  const source: FileSource = {
    name: '/forms',
    isLive: true,
    files: Object.keys(files),
    readJson: async (path) => structuredClone(files[path]),
    assetUrl: () => undefined,
    dispose: () => undefined,
  };
  const index = buildFileIndex(Object.entries(files).map(([path, json]) => ({ path, json })));
  return { source, index };
}

let revision = 0;

async function settle(): Promise<void> {
  for (let step = 0; step < 3; step++) {
    await flushPromises();
    await new Promise((resolve) => requestAnimationFrame(() => resolve(undefined)));
  }
  await flushPromises();
}

async function openCard(): Promise<void> {
  const { source, index } = sourceProps();
  wrapper = mount(FormCard, {
    props: {
      source,
      index,
      entry: index.definitions[0]!,
      zoom: 1,
      options: DEFAULT_OVERLAY_OPTIONS,
      revision,
      // 画面（App.vue）と同じく、選んだ部品を渡し直す。
      onSelect: (selected: SelectedComponent | undefined) => void wrapper.setProps({ selected }),
    },
    attachTo: document.body,
  });
  await settle();
}

async function save(changes: Record<string, unknown>): Promise<void> {
  files = { ...files, ...changes };
  for (const [path, json] of Object.entries(files)) if (json === undefined) delete files[path];
  revision += 1;
  await wrapper.setProps({ ...sourceProps(), revision });
  await settle();
}

const selectedItem = () => wrapper.props('selected')?.item;

describe('ファイルを保存し直したとき', () => {
  it('帳票定義に誤りが入ったら、前の描画の部品の一覧と診断を消す', async () => {
    await openCard();
    expect(wrapper.find('.component-table').exists()).toBe(true);
    await save({ [PATH]: { ...definitionAt(5), pagination: { mode: 'unknown' } } });
    expect(wrapper.find('.pl-document').exists()).toBe(false);
    expect(wrapper.find('.component-table').exists()).toBe(false);
  });

  it('選んでいる部品の詳しい情報を、描き直した結果に合わせる', async () => {
    await openCard();
    await wrapper.find('.component-table tbody tr').trigger('click');
    expect(selectedItem()?.summary.json).toMatchObject({ xMm: 5 });
    await save({ [PATH]: definitionAt(9) });
    expect(selectedItem()?.summary.json).toMatchObject({ xMm: 9 });
  });

  it('選んでいた印字データがなくなったら既定のデータを選び、戻ったら選び直す', async () => {
    files['label-other.json'] = { values: { code: 'OTHER-1' } };
    await openCard();
    const select = wrapper.find('select');
    await select.setValue('file:label-other.json');
    await settle();
    expect(wrapper.find('.pl-document').text()).toContain('OTHER-1');

    await save({ 'label-other.json': undefined });
    expect(select.element.value).toBe(`file:${DATA}`);
    expect(wrapper.find('.pl-document').text()).toContain('DATA-1');

    await save({ 'label-other.json': { values: { code: 'OTHER-2' } } });
    expect(select.element.value).toBe('file:label-other.json');
    expect(wrapper.find('.pl-document').text()).toContain('OTHER-2');
  });
});
