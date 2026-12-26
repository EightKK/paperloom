import { afterEach, describe, expect, it } from 'vitest';
import type { VueWrapper } from '@vue/test-utils';
import type { FixedTableComponent } from '@paperloom/core';
import { collectRenderTrace } from '../src/index.js';
import { layoutFixedTable } from '../src/layout/fixed-table-layout.js';
import { copy, fixedRowsDefinition, flowDefinition, renderForm } from './helpers.js';

/** 列をまたぐセル（まとめの見出し headerGroups と、行の書式の mergedCells）と、最低の高さ（minRowHeightMm）。 */

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

const FIELDS = {
  code: { type: 'string' },
  name: { type: 'string' },
  amount: { type: 'number' },
  memo: { type: 'string' },
};
const HEADER_GROUPS = [
  [{ fromColumn: 1, toColumn: 3, header: '明細' }],
  [{ fromColumn: 1, toColumn: 2, header: '品目' }],
];
const TOTAL_STYLE = {
  when: { field: 'code', equals: '計' },
  fill: '#eeeeee',
  mergedCells: [{ fromColumn: 1, toColumn: 2, field: 'memo', align: 'right', suffix: ' 合計' }],
};
const ROWS = [
  { code: 'A-1', name: '部品', amount: 1, memo: '' },
  { code: '計', name: '描かない', amount: 2, memo: '東和' },
  { code: 'A-1', name: '部品', amount: 3, memo: '' },
];

const columnsOf = (width: object, lower: object | undefined = undefined) => [
  { header: 'コード', field: 'code', ...width },
  { header: '品名', field: 'name', ...width, ...(lower === undefined ? {} : { lower }) },
  { header: '金額', field: 'amount', ...width },
  { header: '摘要', field: 'memo', ...width },
];

function flowWith(table: Record<string, unknown>) {
  const definition = copy(flowDefinition) as Record<string, any>;
  definition.inputs.lists.lines.fields = FIELDS;
  Object.assign(definition.body.children[1], { columns: columnsOf({ weight: 1 }), ...table });
  return definition;
}

const dataOf = (lines: unknown[]) => [{ values: { title: '一覧' }, lists: { lines } }];

/** 行ごとの、セルの文字と、縦・横につなぐ数。 */
const cellsOf = (target: VueWrapper, selector: string) =>
  target
    .findAll(selector)
    .map((row) =>
      row
        .findAll('th, td')
        .map((cell) => [
          cell.text(),
          Number(cell.attributes('rowspan') ?? 1),
          Number(cell.attributes('colspan') ?? 1),
        ]),
    );

function traceOf(target: VueWrapper) {
  const { definition, records } = target.props() as Parameters<typeof collectRenderTrace>[1];
  return collectRenderTrace(target.element as HTMLElement, {
    definition,
    records,
    includeValues: true,
  }).entries;
}

describe('table', () => {
  it('列の見出しは headerAlign に揃え、まとめの見出しは中央のままにする', async () => {
    const definition = flowWith({
      headerGroups: HEADER_GROUPS,
      headerAlign: 'right',
      verticalAlign: 'middle',
    });
    wrapper = await renderForm(definition, dataOf(ROWS));
    const alignOf = (key: string) =>
      wrapper?.get(`[data-pl-cell="${key}"]`).attributes('style') ?? '';
    expect(alignOf('header-0')).toContain('text-align: right');
    expect(alignOf('header-group-0-0')).toContain('text-align: center');
    expect(alignOf('cell-0-0')).not.toContain('text-align: right');
    expect(wrapper.get('table').attributes('style')).toContain('--pl-table-vertical-align: middle');
  });

  it('まとめの見出しを列の見出しの上の段に並べ、見出しのない段は縦につなぐ', async () => {
    wrapper = await renderForm(flowWith({ headerGroups: HEADER_GROUPS }), dataOf(ROWS));
    expect(cellsOf(wrapper, 'thead tr')).toEqual([
      [
        ['明細', 1, 3],
        ['摘要', 3, 1],
      ],
      [
        ['品目', 1, 2],
        ['金額', 2, 1],
      ],
      [
        ['コード', 1, 1],
        ['品名', 1, 1],
      ],
    ]);
  });

  it('条件に合う行だけを横に結合し、範囲の列の値は描かない', async () => {
    wrapper = await renderForm(flowWith({ rowStyles: [TOTAL_STYLE] }), dataOf(ROWS));
    const rows = cellsOf(wrapper, 'tbody tr');
    expect(rows[0]).toHaveLength(4);
    expect(rows[1]).toEqual([
      ['東和 合計', 1, 2],
      ['2', 1, 1],
      ['東和', 1, 1],
    ]);
    const merged = traceOf(wrapper).filter(({ rowIndex }) => rowIndex === 1);
    expect(
      merged.map(({ path, displayText, hiddenReason }) => [
        path.replace('/body/children/1', ''),
        displayText ?? hiddenReason,
      ]),
    ).toEqual([
      ['/columns/0', 'merged'],
      ['/columns/1', 'merged'],
      ['/columns/2', '2'],
      ['/columns/3', '東和'],
      ['/rowStyles/0/mergedCells/0', '東和 合計'],
    ]);
  });

  it('2段の明細では上下2段をつなぎ、下段がすべて結合に入る行は1つの tr にする', async () => {
    const lower = { header: '備考', field: 'memo' };
    const partial = {
      when: { field: 'amount', equals: 3 },
      mergedCells: [{ fromColumn: 3, toColumn: 4, field: 'memo' }],
    };
    const definition = flowWith({
      columns: columnsOf({ weight: 1 }, lower),
      rowStyles: [TOTAL_STYLE, partial],
    });
    wrapper = await renderForm(definition, dataOf(ROWS));
    const rows = cellsOf(wrapper, 'tbody tr');
    expect(rows.map((row) => row.length)).toEqual([4, 1, 3, 3, 1]);
    expect(rows[2]?.[0]).toEqual(['東和 合計', 1, 2]);
    expect(rows[3]?.[2]).toEqual(['', 2, 2]);
  });

  it('最低の高さは、行の書式の指定を優先し、2段の明細では上段と下段に半分ずつ付ける', async () => {
    const lower = { header: '備考', field: 'memo' };
    const definition = flowWith({
      columns: columnsOf({ weight: 1 }, lower),
      minRowHeightMm: 10,
      rowStyles: [{ ...TOTAL_STYLE, minHeightMm: 14 }],
    });
    wrapper = await renderForm(definition, dataOf(ROWS));
    const heights = wrapper
      .findAll('tbody tr')
      .map((row) => (row.element as HTMLElement).style.height);
    expect(heights).toEqual(['5mm', '5mm', '14mm', '5mm', '5mm']);
  });
});

describe('fixedTable', () => {
  const table = {
    type: 'fixedTable',
    source: 'lines',
    xMm: 0,
    yMm: 0,
    rowHeightMm: 10,
    headerHeightMm: 9,
    headerGroups: HEADER_GROUPS,
    rowStyles: [TOTAL_STYLE],
    columns: columnsOf({ widthMm: 20 }),
  } as unknown as FixedTableComponent;

  /** x の位置にある縦線の、上端と下端。 */
  const verticals = (xMm: number, rows: readonly object[]) =>
    layoutFixedTable(
      table,
      3,
      rows.map((row) => ('merged' in row ? table.rowStyles?.[0]?.mergedCells : undefined)),
    )
      .lines.filter((line) => line.fromXMm === xMm && line.toXMm === xMm)
      .map((line) => [line.fromYMm, line.toYMm]);

  it('縦線を、まとめの見出しと結合したセルの中には引かない', () => {
    const rows = [{}, { merged: true }, {}];
    expect(verticals(20, rows)).toEqual([
      [6, 19],
      [29, 39],
    ]);
    expect(verticals(40, rows)).toEqual([[3, 39]]);
    expect(verticals(60, rows)).toEqual([[0, 39]]);
  });

  it('範囲の幅と行の高さの1つのセルにし、次の行の hideRepeated の列は表示する', async () => {
    const definition = copy(fixedRowsDefinition) as Record<string, any>;
    definition.inputs.lists.lines.fields = FIELDS;
    const columns = columnsOf({ widthMm: 20 }).map((column, index) =>
      index === 0 ? { ...column, hideRepeated: true } : column,
    );
    definition.body.children[1] = { ...table, columns };
    wrapper = await renderForm(definition, [{ lists: { lines: ROWS } }]);
    const styleOf = (key: string) =>
      (wrapper?.find(`[data-pl-cell="${key}"]`).element as HTMLElement | undefined)?.style;
    const merged = styleOf('merged-1-0-0');
    expect([merged?.left, merged?.top, merged?.width, merged?.height]).toEqual([
      '0mm',
      '19mm',
      '40mm',
      '10mm',
    ]);
    expect(wrapper.find('[data-pl-cell="cell-1-0"]').exists()).toBe(false);
    expect(wrapper.find('[data-pl-cell="cell-2-0"]').text()).toBe('A-1');
    const group = styleOf('header-group-1-0');
    expect([group?.top, group?.height, group?.width]).toEqual(['3mm', '3mm', '40mm']);
  });
});
