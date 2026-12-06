import { afterEach, describe, expect, it } from 'vitest';
import type { VueWrapper } from '@vue/test-utils';
import type { FixedTableComponent } from '@paperloom/core';
import { layoutFixedTable } from '../src/layout/fixed-table-layout.js';
import { copy, fixedRowsDefinition, flowDefinition, renderForm } from './helpers.js';

/**
 * 表の列の下段（lower、2段の明細）。fixtures の表は children[1]、一覧 lines の項目は name・amount。
 */

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

describe('layoutFixedTable の2段の明細', () => {
  const table: FixedTableComponent = {
    type: 'fixedTable',
    source: 'lines',
    xMm: 0,
    yMm: 0,
    rowHeightMm: 10,
    headerHeightMm: 8,
    columns: [
      { header: 'コード', field: 'code', widthMm: 40, lower: { header: '品名', field: 'name' } },
      { header: '数量', field: 'quantity', widthMm: 20 },
      { header: '単価', field: 'price', widthMm: 30, lower: { header: '原価', field: 'cost' } },
      { header: '金額', field: 'amount', widthMm: 25, lower: { header: '粗利', field: 'gain' } },
    ],
  };

  const tierLines = (borders: FixedTableComponent['borders']) =>
    layoutFixedTable({ ...table, borders }, 2).lines.filter(
      (line) => line.fromYMm === line.toYMm && (line.fromXMm !== 0 || line.toXMm !== 115),
    );

  it('見出しと各行の高さの半分に、下段のある列の範囲だけ横線を引く（続く列は1本にまとめる）', () => {
    expect(tierLines('all')).toEqual(
      [4, 13, 23].flatMap((yMm) => [
        { fromXMm: 0, fromYMm: yMm, toXMm: 40, toYMm: yMm },
        { fromXMm: 60, fromYMm: yMm, toXMm: 115, toYMm: yMm },
      ]),
    );
    expect(tierLines('horizontal')).toHaveLength(6);
  });

  it('外枠だけ・罫線なしの表には、段の間の線を引かない', () => {
    expect(tierLines('outer')).toEqual([]);
    expect(tierLines('none')).toEqual([]);
  });

  it('見出しを出さない表では、行の段の間にだけ引く', () => {
    const lines = layoutFixedTable({ ...table, headerHeightMm: 0 }, 2).lines.filter(
      (line) => line.fromYMm === line.toYMm && line.toXMm === 40,
    );
    expect(lines.map((line) => line.fromYMm)).toEqual([5, 15]);
  });
});

describe('fixedTable の2段の明細', () => {
  function definitionWithLower() {
    const definition = copy(fixedRowsDefinition) as Record<string, any>;
    definition.inputs.lists.lines.fields.code = { type: 'string' };
    definition.body.children[1].headerHeightMm = 8;
    definition.body.children[1].columns = [
      {
        header: 'コード',
        field: 'code',
        widthMm: 40,
        hideRepeated: true,
        lower: { header: '品名', field: 'name', align: 'right' },
      },
      { header: '金額', field: 'amount', widthMm: 30 },
    ];
    return definition;
  }

  /** セルの文字・位置・高さ・揃え（表の左上からの mm）。 */
  function cellsOf(target: VueWrapper) {
    return target.findAll('.pl-cell').map((cell) => {
      const style = (cell.element as HTMLElement).style;
      const content = cell.find('.pl-cell__content').element as HTMLElement;
      return [cell.text(), style.left, style.top, style.height, content.style.textAlign];
    });
  }

  it('下段のある列は見出しと行を半分ずつの上段・下段に分け、ない列は上下をつなぐ', async () => {
    wrapper = await renderForm(definitionWithLower(), [
      { lists: { lines: [{ code: 'A-1', name: '部品A', amount: 100 }] } },
    ]);
    expect(cellsOf(wrapper)).toEqual([
      ['コード', '0mm', '0mm', '4mm', 'center'],
      ['品名', '0mm', '4mm', '4mm', 'center'],
      ['金額', '40mm', '0mm', '8mm', 'center'],
      ['A-1', '0mm', '8mm', '4mm', 'left'],
      ['部品A', '0mm', '12mm', '4mm', 'right'],
      ['100', '40mm', '8mm', '8mm', 'left'],
    ]);
  });

  it('hideRepeated は上段と下段の両方が前の行と同じときに、両方を空欄にする', async () => {
    wrapper = await renderForm(definitionWithLower(), [
      {
        lists: {
          lines: [
            { code: 'A-1', name: '部品A', amount: 1 },
            { code: 'A-1', name: '部品A', amount: 2 },
            { code: 'A-1', name: '部品B', amount: 3 },
          ],
        },
      },
    ]);
    expect(
      cellsOf(wrapper)
        .slice(3)
        .map(([text]) => text),
    ).toEqual(['A-1', '部品A', '1', '2', 'A-1', '部品B', '3']);
  });

  it('バーコードの列に下段を書くと、バーコードを上段に描き、下段に文字を描く', async () => {
    const definition = definitionWithLower();
    definition.body.children[1].columns[0].barcode = { symbology: 'code128' };
    wrapper = await renderForm(definition, [
      { lists: { lines: [{ code: 'A-1', name: '部品A', amount: 100 }] } },
    ]);
    const barcode = wrapper.find('.pl-fixed-table [data-pl-path="/body/children/1/columns/0"]');
    const style = (barcode.element as HTMLElement).style;
    // 上段（行の高さ 8mm の半分）の中に、上下 0.8mm・左右 2mm の余白を取る。
    expect([style.left, style.top, style.width, style.height]).toEqual([
      '2mm',
      '8.8mm',
      '36mm',
      '2.4mm',
    ]);
    expect(
      cellsOf(wrapper)
        .slice(3)
        .map(([text]) => text),
    ).toEqual(['部品A', '100']);
  });
});

describe('table の2段の明細', () => {
  function definitionWithLower() {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.inputs.lists.lines.fields.code = { type: 'string' };
    definition.body.children[1].stripeFill = '#eeeeee';
    definition.body.children[1].columns = [
      {
        header: 'コード',
        field: 'code',
        weight: 2,
        color: '#1565c0',
        lower: { header: '品名', field: 'name', align: 'right' },
      },
      { header: '金額', field: 'amount', weight: 1, format: { type: 'number' } },
    ];
    return definition;
  }

  const lines = [
    { code: 'A-1', name: '部品A', amount: 1000 },
    { code: 'B-2', name: '部品B', amount: 20 },
  ];

  it('見出しと1件の行を上段・下段の2つの tr にし、下段のない列を rowspan で上下につなぐ', async () => {
    wrapper = await renderForm(definitionWithLower(), [{ values: {}, lists: { lines } }]);
    const rowsOf = (selector: string) =>
      wrapper!.findAll(selector).map((row) => ({
        classes: row.classes().filter((name) => name.startsWith('pl-table__')),
        cells: row.findAll('th, td').map((cell) => [cell.text(), cell.attributes('rowspan')]),
      }));
    expect(rowsOf('thead tr')).toEqual([
      {
        classes: [],
        cells: [
          ['コード', undefined],
          ['金額', '2'],
        ],
      },
      { classes: [], cells: [['品名', undefined]] },
    ]);
    expect(rowsOf('tbody tr')).toEqual([
      {
        classes: ['pl-table__upper'],
        cells: [
          ['A-1', undefined],
          ['1,000', '2'],
        ],
      },
      { classes: [], cells: [['部品A', undefined]] },
      {
        classes: ['pl-table__stripe', 'pl-table__upper'],
        cells: [
          ['B-2', undefined],
          ['20', '2'],
        ],
      },
      { classes: ['pl-table__stripe'], cells: [['部品B', undefined]] },
    ]);
  });

  it('下段は自分の揃えと、列の文字の色を使う', async () => {
    wrapper = await renderForm(definitionWithLower(), [{ values: {}, lists: { lines } }]);
    const lower = wrapper.findAll('tbody tr')[1]!.find('td').element as HTMLElement;
    expect([lower.style.textAlign, lower.style.color]).toEqual(['right', '#1565c0']);
  });

  it('下段のない表は、これまでどおり1件を1つの tr にする（偶数件目に背景の印を付ける）', async () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    wrapper = await renderForm(definition, [{ values: {}, lists: { lines } }]);
    expect(wrapper.findAll('thead tr')).toHaveLength(1);
    expect(wrapper.find('[rowspan]').exists()).toBe(false);
    expect(wrapper.findAll('tbody tr').map((row) => row.classes())).toEqual([
      [],
      ['pl-table__stripe'],
    ]);
  });
});
