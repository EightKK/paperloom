import { describe, expect, it } from 'vitest';
import { paginate, resolveFieldValue, rowsPerPageOf, type FormData } from '../src/index.js';
import { fixedRowsDefinition, flowDefinition, labelDefinition } from './fixtures.js';
import { validDefinitionOf } from './helpers.js';

function linesOf(count: number): FormData {
  return {
    lists: {
      lines: Array.from({ length: count }, (_, index) => ({
        name: `品目${index + 1}`,
        amount: 10,
      })),
    },
  };
}

describe('paginate', () => {
  it('fixedRows では一覧を行数ごとにページへ分け、頁計と繰越を計算できる', () => {
    const pages = paginate(validDefinitionOf(fixedRowsDefinition), [linesOf(12)]);
    expect(pages.map((page) => page.scope.page?.rows.length)).toEqual([5, 5, 2]);
    const third = pages[2]!.scope;
    expect(resolveFieldValue('$page.number', third)).toBe(3);
    expect(resolveFieldValue('$page.count', third)).toBe(3);
    expect(resolveFieldValue('$page.sum.amount', third)).toBe(20);
    expect(resolveFieldValue('$page.carriedSum.amount', third)).toBe(100);
  });

  it('fixedRows で行がないときも様式を1ページ描く', () => {
    const pages = paginate(validDefinitionOf(fixedRowsDefinition), [{}]);
    expect(pages).toHaveLength(1);
    expect(pages[0]!.scope.page?.rows).toEqual([]);
  });

  it('single では1件を1ページにし、何件目かを参照できる', () => {
    const records = [{ values: { code: 'A' } }, { values: { code: 'B' } }];
    const pages = paginate(validDefinitionOf(labelDefinition), records);
    expect(pages.map((page) => page.key)).toEqual(['1-1', '2-1']);
    expect(resolveFieldValue('$record.number', pages[1]!.scope)).toBe(2);
    expect(resolveFieldValue('$record.count', pages[1]!.scope)).toBe(2);
  });

  it('flow ではページを分けず、ページの値は参照できない', () => {
    const pages = paginate(validDefinitionOf(flowDefinition), [linesOf(100)]);
    expect(pages).toHaveLength(1);
    expect(resolveFieldValue('$page.number', pages[0]!.scope)).toBeNull();
    expect(resolveFieldValue('$list.lines.count', pages[0]!.scope)).toBe(100);
    expect(resolveFieldValue('$list.lines.sum.amount', pages[0]!.scope)).toBe(1000);
  });
});

describe('rowsPerPageOf', () => {
  it('fixedRows の帳票は rowsPerPage、それ以外は 0', () => {
    expect(rowsPerPageOf({ mode: 'fixedRows', list: 'lines', rowsPerPage: 5 })).toBe(5);
    expect(rowsPerPageOf({ mode: 'single' })).toBe(0);
    expect(rowsPerPageOf({ mode: 'flow' })).toBe(0);
    expect(
      rowsPerPageOf({
        mode: 'labelSheet',
        columns: 2,
        rows: 6,
        labelWidthMm: 70,
        labelHeightMm: 40,
      }),
    ).toBe(0);
  });
});
