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

describe('同じ部品を何度も描く帳票', () => {
  /** 3部複写で、1ページ2行の帳票。 */
  const slip = {
    ...definitionAt(5),
    pagination: { mode: 'fixedRows', list: 'lines', rowsPerPage: 2 },
    copies: [
      { id: 'office', label: '控' },
      { id: 'customer', label: '納品書' },
    ],
    inputs: { lists: { lines: { fields: { name: { type: 'string', label: '品名' } } } } },
    body: {
      type: 'box',
      children: [
        {
          type: 'fixedTable',
          source: 'lines',
          xMm: 0,
          yMm: 0,
          rowHeightMm: 5,
          columns: [{ header: '品名', field: 'name', widthMm: 30 }],
        },
      ],
    },
  };
  const lines = [{ name: '抵抗' }, { name: '抵抗' }, { name: 'ヒューズ' }];

  /** 用紙（0 から）に描いた、品名の列の行のセルを選ぶ。 */
  async function selectCell(sheetIndex: number, rowOnPage: number): Promise<void> {
    const overlay = wrapper.findAll('.overlay__box--cell');
    // 用紙ごとに、見出しと行のセルを描いた順に重ねる（1ページ目は2行、2ページ目は1行）。
    const cellsBefore = [0, 3, 5, 8][sheetIndex] ?? 0;
    await overlay[cellsBefore + 1 + rowOnPage]?.trigger('click');
  }

  it('2ページ目・複写の2部目・同じ値の別の行を、別のものとして選べる', async () => {
    files = { [PATH]: slip, [DATA]: { lists: { lines } } };
    await openCard();
    await selectCell(0, 0);
    const first = selectedItem();
    expect(first).toMatchObject({ value: '抵抗', position: { page: 1, rowIndex: 0 } });
    await selectCell(0, 1);
    expect(selectedItem()).toMatchObject({ value: '抵抗', position: { page: 1, rowIndex: 1 } });
    expect(selectedItem()?.path).toBe(first?.path);
    expect(wrapper.findAll('.overlay__box--selected')).toHaveLength(1);
    await selectCell(1, 0);
    expect(selectedItem()).toMatchObject({ value: 'ヒューズ', position: { page: 2, rowIndex: 2 } });
    await selectCell(2, 0);
    expect(selectedItem()).toMatchObject({
      position: { page: 3, rowIndex: 0, copy: { id: 'customer' } },
    });
  });

  it('描き直しても、選んでいた部・行のものを選んだままにする', async () => {
    files = { [PATH]: slip, [DATA]: { lists: { lines } } };
    await openCard();
    await selectCell(2, 1);
    await save({ [DATA]: { lists: { lines: [...lines, ...lines] } } });
    expect(selectedItem()?.position).toMatchObject({ rowIndex: 1, copy: { id: 'customer' } });
  });

  it('改ページの理由を、2ページ目からの用紙に出す', async () => {
    files = { [PATH]: slip, [DATA]: { lists: { lines } } };
    await openCard();
    expect(wrapper.findAll('.overlay__sheet').map((sheet) => sheet.text())).toEqual([
      '2ページ目・控（改ページの理由：1ページの行数を超えた）',
      '3ページ目・納品書（改ページの理由：次の部）',
      '4ページ目・納品書（改ページの理由：1ページの行数を超えた）',
    ]);
  });

  it('改ページが印刷のときに決まる帳票では、理由を出さずに、そのことを知らせる', async () => {
    const flow = { ...definitionAt(5), pagination: { mode: 'flow' } };
    files = {
      [PATH]: { ...flow, body: { type: 'stack', children: [{ type: 'text', field: 'code' }] } },
    };
    await openCard();
    expect(wrapper.find('.card__info').text()).toContain('印刷のときに決まる');
    expect(wrapper.find('.overlay__sheet').exists()).toBe(false);
  });
});

describe('自動で作った試験データ', () => {
  it('選ぶと、そのデータで描き直す', async () => {
    files = { [PATH]: definitionAt(5), [DATA]: { values: { code: 'DATA-1' } } };
    await openCard();
    await wrapper.find('select').setValue('case:empty');
    await settle();
    expect(wrapper.find('.pl-document').text()).not.toContain('DATA-1');
    expect(wrapper.find('.card__note').exists()).toBe(false);
  });
});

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
