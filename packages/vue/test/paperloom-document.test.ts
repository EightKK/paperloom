import { afterEach, describe, expect, it } from 'vitest';
import { mount, type VueWrapper } from '@vue/test-utils';
import { validateDefinition, type FormDefinition } from '@paperloom/core';
import { nextTick } from 'vue';
import { findMissingFonts, PaperloomDocument } from '../src/index.js';
import {
  copy,
  fixedRowsDefinition,
  flowDefinition,
  labelDefinition,
  labelSheetDefinition,
  renderForm,
  settle,
} from './helpers.js';

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

describe('PaperloomDocument', () => {
  it('ラベルの値とバーコードを描き、描画の完了を示す', async () => {
    wrapper = await renderForm(labelDefinition, [
      { values: { code: 'TAG-001' } },
      { values: { code: 'TAG-002' } },
    ]);
    const sheets = wrapper.findAll('.pl-sheet--paged');
    expect(sheets).toHaveLength(2);
    expect(sheets[1]!.find('[data-pl-path="/body/children/0"]').text()).toBe('TAG-002');
    expect(sheets[0]!.find('.pl-barcode__image').attributes('src')).toMatch(
      /^data:image\/svg\+xml/,
    );
    expect(wrapper.attributes('data-pl-ready')).toBe('true');
    expect(wrapper.emitted('rendered')?.at(-1)).toEqual([[]]);
  });

  it('fixedRows では行数ごとにページを分け、頁計を描く', async () => {
    const lines = Array.from({ length: 7 }, (_, index) => ({
      name: `品目${index + 1}`,
      amount: 100,
    }));
    wrapper = await renderForm(fixedRowsDefinition, { lists: { lines } });
    const sheets = wrapper.findAll('.pl-sheet');
    expect(sheets).toHaveLength(2);
    expect(sheets[1]!.find('[data-pl-path="/body/children/0"]').text()).toBe('2');
    expect(sheets[0]!.find('[data-pl-path="/body/children/2"]').text()).toBe('500');
    expect(sheets[1]!.find('[data-pl-path="/body/children/3"]').text()).toBe('500');
    expect(sheets[1]!.findAll('.pl-cell__content').map((cell) => cell.text())).toEqual([
      '品名',
      '金額',
      '品目6',
      '100',
      '品目7',
      '100',
    ]);
  });

  it('flow では一覧を表として描き、ページは分けない', async () => {
    wrapper = await renderForm(flowDefinition, {
      values: { title: '一覧' },
      lists: {
        lines: [
          { name: 'A', amount: 1200 },
          { name: 'B', amount: 34 },
        ],
      },
    });
    expect(wrapper.findAll('.pl-sheet--flow')).toHaveLength(1);
    expect(
      wrapper.findAll('tbody tr').map((row) => row.findAll('td').map((cell) => cell.text())),
    ).toEqual([
      ['A', '1,200'],
      ['B', '34'],
    ]);
    expect(wrapper.find('[data-pl-path="/body/children/2"]').text()).toBe('1234');
  });

  it('帳票定義の formats と texts を、文字・表・固定行数の表で使う', async () => {
    const flow = copy(flowDefinition) as Record<string, any>;
    flow.formats = { amount: { type: 'number', grouping: false, negative: 'triangle' } };
    flow.texts = { heading: '御中', colAmount: 'Amount' };
    flow.body.children[1].columns[1].format = 'amount';
    flow.body.children[1].columns[1].header = '$text.colAmount';
    flow.body.children.push({ type: 'text', field: '$text.heading' });
    wrapper = await renderForm(flow, {
      values: { title: '一覧' },
      lists: { lines: [{ name: 'A', amount: -1200 }] },
    });
    expect(wrapper.find('tbody td:nth-child(2)').text()).toBe('△1200');
    expect(wrapper.find('thead th:nth-child(2)').text()).toBe('Amount');
    expect(wrapper.find('[data-pl-path="/body/children/3"]').text()).toBe('御中');
    wrapper.unmount();

    const slip = copy(fixedRowsDefinition) as Record<string, any>;
    slip.formats = { amount: { type: 'number', negative: 'parentheses' } };
    slip.texts = { colAmount: 'Amount' };
    slip.body.children[1].columns[1].format = 'amount';
    slip.body.children[1].columns[1].header = '$text.colAmount';
    wrapper = await renderForm(slip, { lists: { lines: [{ name: 'B', amount: -3400 }] } });
    const cellTexts = wrapper.findAll('.pl-cell__content').map((cell) => cell.text());
    expect(cellTexts).toContain('(3,400)');
    expect(cellTexts).toContain('Amount');
  });

  it('描けない部品を render.* の診断結果として通知する', async () => {
    const definition = copy(labelDefinition);
    definition.body.children[1]!.symbology = 'ean13';
    (definition.body.children as unknown[]).push({
      type: 'image',
      src: 'logo.png',
      xMm: 50,
      yMm: 0,
      widthMm: 10,
      heightMm: 5,
    });
    wrapper = await renderForm(definition, { values: { code: 'NOT-A-JAN' } });
    const issues =
      wrapper.emitted<[{ code: string; path: string }[]]>('rendered')?.at(-1)?.[0] ?? [];
    expect(issues.map(({ code, path }) => ({ code, path }))).toEqual([
      { code: 'render.barcode_invalid', path: '/body/children/1' },
      { code: 'render.asset_missing', path: '/body/children/3' },
    ]);
  });

  it('画像は利用側の関数で参照先を解決する', async () => {
    const definition = copy(labelDefinition);
    (definition.body.children as unknown[]).push({
      type: 'image',
      src: 'logo.png',
      xMm: 50,
      yMm: 0,
      widthMm: 10,
      heightMm: 5,
    });
    wrapper = await renderForm(
      definition,
      { values: { code: 'A' } },
      (path) => `https://assets.example/${path}`,
    );
    expect(wrapper.find('.pl-image__content').attributes('src')).toBe(
      'https://assets.example/logo.png',
    );
  });

  it('印刷用の @page を文書に設定し、外すと取り除く', async () => {
    wrapper = await renderForm(labelDefinition, { values: { code: 'A' } });
    expect(document.head.querySelector('style[data-paperloom-page]')?.textContent).toBe(
      '@page { size: 70mm 40mm; margin: 0mm; }',
    );
    wrapper.unmount();
    wrapper = undefined;
    expect(document.head.querySelector('style[data-paperloom-page]')).toBeNull();
  });

  it('帳票を2つ表示しているときは、片方を外しても残った帳票の @page を保つ', async () => {
    const small = copy(labelDefinition) as Record<string, any>;
    small.paper = { widthMm: 100, heightMm: 50, marginMm: 0 };
    const pageCss = () => document.head.querySelector('style[data-paperloom-page]')?.textContent;
    // 途中で失敗しても、ほかのテストに帳票を残さないよう、表示中のものを覚えておく。
    const opened = new Set<VueWrapper>();
    const open = async (definition: unknown, code: string) => {
      const opening = await renderForm(definition, { values: { code } });
      opened.add(opening);
      return opening;
    };
    const close = (closing: VueWrapper) => {
      opened.delete(closing);
      closing.unmount();
    };
    try {
      const first = await open(labelDefinition, 'A');
      const second = await open(small, 'B');
      expect(pageCss()).toBe('@page { size: 100mm 50mm; margin: 0mm; }');

      close(second);
      expect(pageCss()).toBe('@page { size: 70mm 40mm; margin: 0mm; }');

      await open(small, 'C');
      close(first);
      expect(pageCss()).toBe('@page { size: 100mm 50mm; margin: 0mm; }');
      expect(document.head.querySelectorAll('style[data-paperloom-page]')).toHaveLength(1);
    } finally {
      opened.forEach(close);
    }
    expect(pageCss()).toBeUndefined();
  });

  it('書体（fontFamily）を変えたら、描き直して診断結果を通知する', async () => {
    wrapper = await renderForm(labelDefinition, { values: { code: 'A' } });
    const count = wrapper.emitted('rendered')?.length ?? 0;
    await wrapper.setProps({ fontFamily: 'serif' });
    await settle();
    expect(wrapper.emitted('rendered')?.length).toBe(count + 1);
    expect(wrapper.attributes('data-pl-ready')).toBe('true');
  });
});

describe('書体（font）', () => {
  it('帳票全体の書体は用紙の CSS 変数に、部品の書体は要素のスタイルになる', async () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.font = 'mincho';
    definition.body.children[0].font = 'rounded';
    wrapper = await renderForm(definition, [{ values: { code: 'TAG-001' } }]);
    const sheet = wrapper.find('.pl-sheet').element as HTMLElement;
    expect(sheet.style.getPropertyValue('--pl-font-family')).toBe('"BIZ UDMincho", serif');
    const text = wrapper.find('[data-pl-path="/body/children/0"]').element as HTMLElement;
    expect(text.style.fontFamily).toContain('Zen Maru Gothic');
  });

  it('読み込まれていない書体を render.font_unavailable として返す', () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.font = 'mincho';
    definition.body.children[0].font = 'rounded';
    const issues = findMissingFonts(definition as FormDefinition, [{ family: '"BIZ UDMincho"' }]);
    expect(issues.map(({ code, path }) => ({ code, path }))).toEqual([
      { code: 'render.font_unavailable', path: '/body/children/0/font' },
    ]);
  });

  describe('読み込みに失敗した書体', () => {
    const definition = () => {
      const input = copy(labelDefinition) as Record<string, any>;
      input.font = 'mincho';
      return input as FormDefinition;
    };
    const paths = (faces: { family: string; status?: string }[]) =>
      findMissingFonts(definition(), faces).map(({ code, path }) => ({ code, path }));

    it('登録した書体がすべて error なら、使えない書体として返す', () => {
      expect(paths([{ family: '"BIZ UDMincho"', status: 'error' }])).toEqual([
        { code: 'render.font_unavailable', path: '/font' },
      ]);
      const [issue] = findMissingFonts(definition(), [{ family: 'BIZ UDMincho', status: 'error' }]);
      expect(issue?.message).toContain('読み込みに失敗しました');
    });

    it('error の断片があっても、読み込めた断片が1つあれば使える', () => {
      expect(
        paths([
          { family: 'BIZ UDMincho', status: 'error' },
          { family: 'BIZ UDMincho', status: 'loaded' },
        ]),
      ).toEqual([]);
    });

    it('unloaded・loading の断片は使えない扱いにしない（使われない断片は読み込まれない）', () => {
      for (const status of ['unloaded', 'loading', 'loaded', undefined]) {
        expect(paths([{ family: 'BIZ UDMincho', status }])).toEqual([]);
      }
      expect(
        paths([
          { family: 'BIZ UDMincho', status: 'unloaded' },
          { family: 'BIZ UDMincho', status: 'error' },
        ]),
      ).toEqual([]);
    });
  });
});

describe('ラベル用紙（labelSheet）', () => {
  it('1件を1面として用紙に並べ、使用済みの面を飛ばす', async () => {
    const records = Array.from({ length: 13 }, (_, index) => ({
      values: { code: `TAG-${index + 1}` },
    }));
    wrapper = await renderForm(labelSheetDefinition, records, undefined, 3);
    const sheets = wrapper.findAll('.pl-sheet');
    expect(sheets).toHaveLength(2);
    const labels = sheets[0]!.findAll('.pl-label');
    expect(labels).toHaveLength(9);
    const first = labels[0]!.element as HTMLElement;
    expect([first.style.left, first.style.top]).toEqual(['105mm', '64mm']);
    expect(labels[0]!.find('[data-pl-path="/body/children/0"]').text()).toBe('TAG-1');
    expect(sheets[1]!.findAll('.pl-label')).toHaveLength(4);
  });
});

describe('桁枠（cells）', () => {
  it('右詰めで1文字ずつ枠に入れ、区切り線を描く', async () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.body.children[0].cells = { count: 8, align: 'right', lineMm: 0.2 };
    wrapper = await renderForm(definition, [{ values: { code: '12345' } }]);
    const cells = wrapper.findAll('.pl-cells__cell').map((cell) => cell.text());
    expect(cells).toEqual(['', '', '', '1', '2', '3', '4', '5']);
    expect(wrapper.findAll('.pl-cells__lines line')).toHaveLength(7);
  });
});

describe('表示する条件（when）', () => {
  it('条件を満たさない部品は描かない', async () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.body.children[0].when = { field: 'quantity', greaterThan: 0 };
    wrapper = await renderForm(definition, [
      { values: { code: 'TAG-001', quantity: 5 } },
      { values: { code: 'TAG-002', quantity: 0 } },
    ]);
    const sheets = wrapper.findAll('.pl-sheet');
    expect(sheets[0]!.find('[data-pl-path="/body/children/0"]').exists()).toBe(true);
    expect(sheets[1]!.find('[data-pl-path="/body/children/0"]').exists()).toBe(false);
  });
});

describe('表の列のバーコード（barcode）', () => {
  it('table：行ごとにバーコードを描き、値が空の行には描かない', async () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.body.children[1].columns[0].barcode = { symbology: 'code128', heightMm: 6 };
    wrapper = await renderForm(definition, [
      {
        values: { title: '一覧' },
        lists: { lines: [{ name: 'A-001', amount: 1 }, { amount: 2 }] },
      },
    ]);
    const cells = wrapper.findAll('tbody td:first-child');
    expect(cells[0]!.find('.pl-barcode__image').exists()).toBe(true);
    expect(cells[0]!.find('[data-pl-path="/body/children/1/columns/0"]').exists()).toBe(true);
    expect(cells[1]!.find('.pl-barcode').exists()).toBe(false);
    expect(wrapper.emitted('rendered')?.at(-1)).toEqual([[]]);
  });

  it('fixedTable：セルの内側にバーコードを置き、文字のセルは作らない', async () => {
    const definition = copy(fixedRowsDefinition) as Record<string, any>;
    definition.body.children[1].columns[0].barcode = { symbology: 'qrcode' };
    wrapper = await renderForm(definition, [
      {
        lists: {
          lines: [
            { name: 'A-001', amount: 1 },
            { name: 'A-002', amount: 2 },
          ],
        },
      },
    ]);
    const barcodes = wrapper.findAll('.pl-fixed-table .pl-barcode');
    expect(barcodes).toHaveLength(2);
    const first = barcodes[0]!.element as HTMLElement;
    expect([first.style.width, first.style.height]).toEqual(['98.4mm', '6.4mm']);
    expect(wrapper.findAll('.pl-cell__content').map((cell) => cell.text())).not.toContain('A-001');
  });
});

describe('Object.prototype の名前の一覧', () => {
  it('table：印字データにない一覧 toString は行のない表にする', async () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.inputs.lists = { toString: definition.inputs.lists.lines };
    definition.body.children[1].source = 'toString';
    definition.body.children[2].field = '$list.toString.sum.amount';
    wrapper = await renderForm(definition, [{ values: { title: '一覧' } }]);
    expect(wrapper.findAll('tbody tr')).toHaveLength(0);
    expect(wrapper.attributes('data-pl-ready')).toBe('true');
  });
});

describe('描画の途中で外す', () => {
  async function mountAndUnmount(waitBeforeUnmount: () => Promise<void>): Promise<unknown[]> {
    const errors: unknown[] = [];
    const definition = validateDefinition(copy(labelDefinition));
    if (!definition.ok) throw new Error('定義が正しくありません');
    const mounted = mount(PaperloomDocument, {
      props: { definition: definition.value, records: [{ values: { code: 'TAG-001' } }] },
      attachTo: document.body,
      global: { config: { errorHandler: (error) => void errors.push(error) } },
    });
    await waitBeforeUnmount();
    mounted.unmount();
    await settle();
    return errors;
  }

  it('描き始めてすぐに外しても例外にならない', async () => {
    expect(await mountAndUnmount(async () => undefined)).toEqual([]);
  });

  it('フォントや画像を待っているあいだに外しても例外にならない', async () => {
    expect(await mountAndUnmount(() => nextTick())).toEqual([]);
  });
});
