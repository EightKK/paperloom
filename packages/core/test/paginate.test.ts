import { describe, expect, it } from 'vitest';
import {
  paginate,
  resolveFieldValue,
  validateDefinition,
  type FormData,
  type FormDefinition,
} from '../src/index.js';
import { fixedRowsDefinition, flowDefinition, labelDefinition } from './fixtures.js';

function definitionOf(input: unknown): FormDefinition {
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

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
    const pages = paginate(definitionOf(fixedRowsDefinition), [linesOf(12)]);
    expect(pages.map((page) => page.scope.page?.rows.length)).toEqual([5, 5, 2]);
    const third = pages[2]!.scope;
    expect(resolveFieldValue('$page.number', third)).toBe(3);
    expect(resolveFieldValue('$page.count', third)).toBe(3);
    expect(resolveFieldValue('$page.sum.amount', third)).toBe(20);
    expect(resolveFieldValue('$page.carriedSum.amount', third)).toBe(100);
  });

  it('fixedRows で行がないときも様式を1ページ描く', () => {
    const pages = paginate(definitionOf(fixedRowsDefinition), [{}]);
    expect(pages).toHaveLength(1);
    expect(pages[0]!.scope.page?.rows).toEqual([]);
  });

  it('single では1件を1ページにし、何件目かを参照できる', () => {
    const records = [{ values: { code: 'A' } }, { values: { code: 'B' } }];
    const pages = paginate(definitionOf(labelDefinition), records);
    expect(pages.map((page) => page.key)).toEqual(['1-1', '2-1']);
    expect(resolveFieldValue('$record.number', pages[1]!.scope)).toBe(2);
    expect(resolveFieldValue('$record.count', pages[1]!.scope)).toBe(2);
  });

  it('flow ではページを分けず、ページの値は参照できない', () => {
    const pages = paginate(definitionOf(flowDefinition), [linesOf(100)]);
    expect(pages).toHaveLength(1);
    expect(resolveFieldValue('$page.number', pages[0]!.scope)).toBeNull();
    expect(resolveFieldValue('$list.lines.count', pages[0]!.scope)).toBe(100);
    expect(resolveFieldValue('$list.lines.sum.amount', pages[0]!.scope)).toBe(1000);
  });
});
