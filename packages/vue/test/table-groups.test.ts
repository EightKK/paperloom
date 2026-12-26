import { afterEach, describe, expect, it } from 'vitest';
import { collectDiagnostics, collectRenderTrace } from '../src/index.js';
import { copy, flowDefinition, renderForm } from './helpers.js';

/** 表のグループ（group）と、行ごとの改ページの指定（rowBreaks）。改ページの位置は print-check で確かめる。 */

let wrapper: Awaited<ReturnType<typeof renderForm>> | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

const GROUP = {
  by: 'code',
  header: { field: 'customer', prefix: '得意先：', fill: '#eeeeee' },
  keepTogether: true,
};
const ROW_BREAKS = [
  { when: { field: 'name', equals: '小計' }, rule: 'keepWithPrevious' },
  { when: { field: 'name', equals: '改ページ' }, rule: 'pageBreakBefore' },
];
const ROWS = [
  { code: 'A', customer: '甲社', name: '部品', amount: 1 },
  { code: 'A', customer: '甲社', name: '小計', amount: 1 },
  { code: 'B', customer: '乙社', name: '部品', amount: 2 },
  { code: 'B', customer: '乙社', name: '改ページ', amount: 2 },
  { name: '備考' },
];

function definitionWith(table: Record<string, unknown>) {
  const definition = copy(flowDefinition) as Record<string, any>;
  Object.assign(definition.inputs.lists.lines.fields, {
    code: { type: 'string' },
    customer: { type: 'string' },
  });
  Object.assign(definition.body.children[1], table);
  return definition;
}

const dataOf = (lines: unknown[]) => [{ values: { title: '一覧' }, lists: { lines } }];

describe('グループのある表', () => {
  it('グループごとの表に見出しを付け、値が空の行には付けない', async () => {
    wrapper = await renderForm(definitionWith({ group: GROUP }), dataOf(ROWS));
    const groups = wrapper.findAll('.pl-table-groups > tbody > tr');
    expect(
      groups.map((group) => [
        group.find('thead').exists() ? group.find('thead').text() : undefined,
        group.findAll('tbody tr').length,
        group.classes('pl-table-groups__keep-together'),
      ]),
    ).toEqual([
      ['得意先：甲社', 2, true],
      ['得意先：乙社', 2, true],
      [undefined, 1, false],
    ]);
    const style = (groups[0]?.find('thead td').element as HTMLElement).style;
    expect([style.backgroundColor, style.fontWeight]).toEqual(['#eeeeee', '700']);
  });

  it('偶数行の背景は、グループで数え直さず一覧全体で数える', async () => {
    const definition = definitionWith({ group: GROUP, stripeFill: '#f5f5f5' });
    const rows = [ROWS[0], ROWS[2], ROWS[3]];
    wrapper = await renderForm(definition, dataOf(rows));
    const stripes = wrapper.findAll('.pl-table--joined tbody tr');
    expect(stripes.map((row) => row.classes('pl-table__stripe'))).toEqual([false, true, false]);
  });

  it('グループの見出しを、最初の行の値で記録する', async () => {
    wrapper = await renderForm(definitionWith({ group: GROUP }), dataOf(ROWS));
    const { definition, records } = wrapper.props();
    const trace = collectRenderTrace(wrapper.element as HTMLElement, {
      definition,
      records,
      includeValues: true,
    });
    const headers = trace.entries.filter((entry) => entry.type === 'groupHeader');
    expect(
      headers.map(({ path, rowIndex, sourceField, value, displayText }) => [
        path,
        rowIndex,
        sourceField,
        value,
        displayText,
      ]),
    ).toEqual([
      ['/body/children/1/group/header', 0, 'customer', '甲社', '得意先：甲社'],
      ['/body/children/1/group/header', 2, 'customer', '乙社', '得意先：乙社'],
    ]);
    expect(trace.entries.filter((entry) => entry.type === 'cell')).toHaveLength(ROWS.length * 2);
  });

  it('行がなければ、グループのない表と同じく emptyText を描く', async () => {
    const definition = definitionWith({ group: GROUP, emptyText: '明細なし' });
    wrapper = await renderForm(definition, dataOf([]));
    expect(wrapper.find('.pl-table-groups').exists()).toBe(false);
    expect(wrapper.find('[data-pl-cell="empty"]').text()).toBe('明細なし');
  });
});

describe('改ページの指定', () => {
  it('すべての列を横に結合した行があっても、1ページに収まらない行を調べられる', async () => {
    const definition = definitionWith({
      group: GROUP,
      rowStyles: [
        {
          when: { field: 'name', equals: '小計' },
          mergedCells: [{ fromColumn: 1, toColumn: 2, field: 'name' }],
        },
      ],
    });
    wrapper = await renderForm(definition, dataOf(ROWS));
    expect(collectDiagnostics(wrapper.element as HTMLElement)).toEqual([]);
  });

  it('行ごとの指定を、行の前の改ページにする', async () => {
    wrapper = await renderForm(definitionWith({ rowBreaks: ROW_BREAKS }), dataOf(ROWS));
    const rows = wrapper.findAll('tbody tr');
    expect(rows.map((row) => row.classes().filter((name) => name !== 'pl-table__stripe'))).toEqual([
      [],
      ['pl-table__keep-with-previous'],
      [],
      ['pl-table__page-break'],
      [],
    ]);
  });

  it('グループごとの改ページは、2つ目からのグループの前でする', async () => {
    const definition = definitionWith({ group: { ...GROUP, pageBreak: true } });
    wrapper = await renderForm(definition, dataOf(ROWS));
    const groups = wrapper.findAll('.pl-table-groups > tbody > tr');
    expect(groups.map((group) => group.classes('pl-table__page-break'))).toEqual([
      false,
      true,
      true,
    ]);
  });
});

describe('1ページに収まらない行', () => {
  const PX_PER_MM = 96 / 25.4;

  /** 画面の大きさを持たない環境なので、列の見出し・グループの見出し・行の高さ（mm）を直接与える。 */
  async function codesWith(table: Record<string, unknown>, tallRowMm: number): Promise<string[]> {
    wrapper = await renderForm(definitionWith(table), dataOf(ROWS));
    const setHeight = (element: Element, mm: number) =>
      Object.defineProperty(element, 'getBoundingClientRect', {
        configurable: true,
        value: () => ({ width: 100, height: mm * PX_PER_MM }),
      });
    wrapper.findAll('thead').forEach((head) => setHeight(head.element, 10));
    wrapper.findAll('tbody tr').forEach((row) => setHeight(row.element, 5));
    const tall = wrapper.find('[data-pl-cell="cell-2-0"]').element.parentElement;
    if (tall !== null) setHeight(tall, tallRowMm);
    return collectDiagnostics(wrapper.element as HTMLElement)
      .filter((issue) => issue.code === 'render.row_too_tall')
      .map((issue) => `${issue.severity} ${issue.path} ${issue.message.slice(0, 9)}`);
  }

  // 用紙は A4・余白 12mm なので、描ける高さは 273mm。
  const ERROR = ['error /body/children/1 一覧の 3 行目が'];

  it.each([
    ['グループの見出しと合わせて入る', { group: GROUP }, 253, []],
    ['グループの見出しの分だけ入らない', { group: GROUP }, 254, ERROR],
    ['rowBreaks だけの表では、列の見出しだけを引く', { rowBreaks: ROW_BREAKS }, 263, []],
    ['rowBreaks だけの表でも、入らなければ知らせる', { rowBreaks: ROW_BREAKS }, 264, ERROR],
    ['改ページの指定がない表では、分けて描くので知らせない', {}, 400, []],
  ])('%s', async (_, table, tallRowMm, expected) => {
    expect(await codesWith(table, tallRowMm)).toEqual(expected);
  });
});
