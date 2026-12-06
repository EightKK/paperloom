import { afterEach, describe, expect, it } from 'vitest';
import type { VueWrapper } from '@vue/test-utils';
import { copy, fixedRowsDefinition, flowDefinition, renderForm } from './helpers.js';

/** 表の行ごとの描き分け：行の書式（rowStyles）・同じ値の省略（hideRepeated）・最終ページ（$page.isLast）。 */

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

describe('行の書式（rowStyles）', () => {
  const rowStyles = [
    { when: { field: 'amount', greaterThan: 100 }, fill: '#fff3c4', color: '#c62828', bold: true },
    { when: { field: 'name', equals: '小計' }, bold: true },
  ];

  it('table：最初に満たした書式で、行のセルの背景・文字の色・太さを変える', async () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.body.children[1].stripeFill = '#eeeeee';
    definition.body.children[1].columns[1].backgroundColor = '#dddddd';
    definition.body.children[1].rowStyles = rowStyles;
    wrapper = await renderForm(definition, [
      {
        values: { title: '一覧' },
        lists: {
          lines: [
            { name: '部品', amount: 500 },
            { name: '小計', amount: 50 },
            { name: '部品', amount: 1 },
          ],
        },
      },
    ]);
    const styles = wrapper.findAll('tbody tr').map((row) =>
      row.findAll('td').map((cell) => {
        const style = (cell.element as HTMLElement).style;
        return [style.backgroundColor, style.color, style.fontWeight];
      }),
    );
    expect(styles).toEqual([
      [
        ['#fff3c4', '#c62828', '700'],
        ['#fff3c4', '#c62828', '700'],
      ],
      [
        ['', '', '700'],
        ['#dddddd', '', '700'],
      ],
      [
        ['', '', ''],
        ['#dddddd', '', ''],
      ],
    ]);
  });

  it('fixedTable：書式のある行に背景を敷き、セルの文字の色と太さを変える', async () => {
    const definition = copy(fixedRowsDefinition) as Record<string, any>;
    definition.body.children[1].rowStyles = rowStyles;
    wrapper = await renderForm(definition, [
      {
        lists: {
          lines: [
            { name: '部品', amount: 1 },
            { name: '部品', amount: 500 },
          ],
        },
      },
    ]);
    const fills = wrapper.findAll('.pl-fixed-table__row-fill').map((fill) => {
      const style = (fill.element as HTMLElement).style;
      return [style.top, style.height, style.backgroundColor];
    });
    expect(fills).toEqual([['14mm', '8mm', '#fff3c4']]);
    const cells = wrapper
      .findAll('.pl-cell')
      .map((cell) => [
        cell.text(),
        (cell.element as HTMLElement).style.color,
        (cell.find('.pl-cell__content').element as HTMLElement).style.fontWeight,
      ]);
    expect(cells.slice(2)).toEqual([
      ['部品', '', '400'],
      ['1', '', '400'],
      ['部品', '#c62828', '700'],
      ['500', '#c62828', '700'],
    ]);
  });
});

describe('同じ値の省略（hideRepeated）と最終ページ（$page.isLast）', () => {
  it('fixedTable：前の行と同じ値を空欄にし、ページの最初の行では表示する', async () => {
    const definition = copy(fixedRowsDefinition) as Record<string, any>;
    definition.pagination.rowsPerPage = 2;
    definition.body.children[1].columns[0].hideRepeated = true;
    definition.body.children[3].when = { field: '$page.isLast', equals: true };
    const lines = [
      { name: '部品A', amount: 1 },
      { name: '部品A', amount: 2 },
      { name: '部品A', amount: 3 },
      { name: '部品B', amount: 4 },
    ];
    wrapper = await renderForm(definition, [{ lists: { lines } }]);
    const sheets = wrapper.findAll('.pl-sheet');
    const bodyTexts = sheets.map((sheet) =>
      sheet
        .findAll('.pl-cell')
        .slice(2)
        .map((cell) => cell.text()),
    );
    expect(bodyTexts).toEqual([
      ['部品A', '1', '2'],
      ['部品A', '3', '部品B', '4'],
    ]);
    const carried = sheets.map((sheet) => sheet.find('[data-pl-path="/body/children/3"]').exists());
    expect(carried).toEqual([false, true]);
  });
});
