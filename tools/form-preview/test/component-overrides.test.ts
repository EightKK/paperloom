// @vitest-environment happy-dom
import { mount } from '@vue/test-utils';
import type { ResolvedOverride } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import ComponentInspector from '../src/components/ComponentInspector.vue';
import ComponentTable from '../src/components/ComponentTable.vue';
import { loadPreview } from '../src/forms/load-preview.js';
import type { OverlayItem } from '../src/inspect/measure-sheet.js';
import type { SelectedComponent } from '../src/overlay-options.js';
import type { FileSource } from '../src/sources/file-source.js';

/** 派生定義で変えた部品の表示。 */

const textAt = (yMm: number, id: string) => ({
  ...{ type: 'text', id, text: id, xMm: 0, yMm, widthMm: 40, heightMm: 5 },
});
const FILES: Readonly<Record<string, unknown>> = {
  'base.json': {
    ...{ formatVersion: 1, id: 'base', version: 1, title: '基', inputs: {} },
    paper: { widthMm: 60, heightMm: 40, marginMm: 0 },
    pagination: { mode: 'single' },
    body: { type: 'box', children: [textAt(0, 'title'), textAt(10, 'note')] },
  },
  'a.json': {
    ...{ formatVersion: 1, id: 'a', version: 1, title: 'A', extends: 'base.json' },
    overrides: { note: { yMm: 20, fontPt: 12 } },
  },
};
const source: FileSource = {
  ...{ name: '/forms', isLive: false, files: Object.keys(FILES) },
  readJson: async (path) => structuredClone(FILES[path]),
  assetUrl: () => undefined,
  dispose: () => undefined,
};

const load = () => loadPreview(source, 'a.json', { kind: 'sample', style: 'label' });

/** 画面で測った結果の代わり。表示に使う項目だけを持つ。 */
function itemAt(path: string): OverlayItem {
  const summary = {
    ...{ path, type: 'text', typeLabel: '文字', content: { kind: 'text', text: '' } },
    ...{ geometry: {}, columns: [], json: {} },
  };
  const boxMm = { x: 0, y: 0, width: 1, height: 1 };
  const position = { sheetNumber: 1, page: 1 };
  return {
    key: path,
    path,
    summary,
    boxMm,
    position,
    columnCapacities: [],
  } as unknown as OverlayItem;
}
const NOTE = '/body/children/1';

describe('派生定義で変えた部品', () => {
  it('プレビューに、変えた属性を渡す', async () => {
    const { overrides } = await load();
    expect(overrides).toEqual<ResolvedOverride[]>([
      { componentId: 'note', path: NOTE, attribute: 'yMm', before: 10, after: 20 },
      { componentId: 'note', path: NOTE, attribute: 'fontPt', after: 12 },
    ]);
  });

  it('部品の一覧で、変えた部品だけに印を付ける', async () => {
    const { overrides } = await load();
    const items = [itemAt('/body/children/0'), itemAt(NOTE)];
    const wrapper = mount(ComponentTable, { props: { items, overrides } });
    const rows = wrapper.findAll('tbody tr').map((row) => row.text().includes('派生定義で変更'));
    expect(rows).toEqual([false, true]);
    wrapper.unmount();
  });

  it('部品の詳しい情報に、基の値とこの帳票の値を出す', async () => {
    const { overrides } = await load();
    const item = itemAt(NOTE);
    const selected: SelectedComponent = {
      ...{ formTitle: 'A', cardKey: 'a.json', item, items: [item], issues: [], parts: [] },
      overrides,
    };
    const wrapper = mount(ComponentInspector, { props: { selected } });
    const lines = wrapper.findAll('.inspector__columns li').map((line) => line.text());
    expect(lines).toEqual(['上端の位置（mm）：10 → 20', '文字の大きさ（pt）：指定なし → 12']);
    wrapper.unmount();
  });
});
