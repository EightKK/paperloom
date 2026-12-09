import { describe, expect, it } from 'vitest';
import { paginate, resolveFieldValue, sumOf, type Row, type RenderScope } from '../src/index.js';
import { createRunningTotals } from '../src/values/running-totals.js';
import { copy, fixedRowsDefinition } from './fixtures.js';
import { validDefinitionOf } from './helpers.js';

const detail = { field: 'kind', equals: 'detail' } as const;

describe('一覧の行の累計（RunningTotals）', () => {
  const rows: Row[] = [
    { kind: 'detail', amount: 0.1 },
    { kind: 'detail', amount: 0.7 },
    { kind: 'subtotal', amount: 0.8 },
    { kind: 'detail', amount: 0.105 },
    { kind: 'detail', amount: 'x' },
    { kind: 'detail', amount: null },
    { kind: 'detail' },
  ];

  it('先頭から end 行の手前までの、条件を満たす数値の行を足す', () => {
    const totals = createRunningTotals();
    expect([0, 1, 2, 3, 4, 7].map((end) => totals.sumBefore(rows, detail, 'amount', end))).toEqual([
      0, 0.1, 0.8, 0.8, 0.905, 0.905,
    ]);
    expect(totals.sumBefore(rows, undefined, 'amount', rows.length)).toBe(1.705);
  });

  it('どの end でも、その手前までの行を sumOf で足した値と同じになる', () => {
    const totals = createRunningTotals();
    const amounts = Array.from({ length: 50 }, (_, index) => ({ amount: (index * 37) / 1000 }));
    for (let end = 0; end <= amounts.length; end++) {
      expect(totals.sumBefore(amounts, undefined, 'amount', end)).toBe(
        sumOf(amounts.slice(0, end), 'amount'),
      );
    }
  });

  it('end が範囲の外なら、0 行か全部の行にする', () => {
    const totals = createRunningTotals();
    expect(totals.sumBefore(rows, detail, 'amount', -1)).toBe(0);
    expect(totals.sumBefore(rows, detail, 'amount', Number.POSITIVE_INFINITY)).toBe(0.905);
  });

  it('同じ一覧でも、項目と条件が変われば数え直す', () => {
    const totals = createRunningTotals();
    const lines: Row[] = [
      { kind: 'detail', amount: 1, quantity: 10 },
      { kind: 'subtotal', amount: 1, quantity: 10 },
    ];
    expect(totals.sumBefore(lines, detail, 'amount', 2)).toBe(1);
    expect(totals.sumBefore(lines, detail, 'quantity', 2)).toBe(10);
    expect(totals.sumBefore(lines, undefined, 'amount', 2)).toBe(2);
    expect(totals.sumBefore(lines, detail, 'amount', 2)).toBe(1);
  });
});

describe('paginate を通さずに作った scope の合計と繰越', () => {
  it('累計がなくても、paginate のページと同じ値になる', () => {
    const definition = validDefinitionOf(copy(fixedRowsDefinition));
    const lines = Array.from({ length: 7 }, (_, index) => ({
      name: `N${index}`,
      amount: index % 2 === 0 ? 0.7 : 0.105,
    }));
    const references = ['$page.sum.amount', '$page.carriedSum.amount', '$list.lines.sum.amount'];
    const pages = paginate(definition, [{ lists: { lines } }]);
    const valuesOf = (scope: RenderScope) =>
      references.map((reference) => resolveFieldValue(reference, scope));
    const expected = [
      [2.31, 0, 3.115],
      [0.805, 2.31, 3.115],
    ];
    expect(pages.map((page) => valuesOf(page.scope))).toEqual(expected);
    expect(pages.map((page) => valuesOf({ ...page.scope, runningTotals: undefined }))).toEqual(
      expected,
    );
  });
});
