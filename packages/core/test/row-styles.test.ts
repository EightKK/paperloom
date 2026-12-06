import { describe, expect, it } from 'vitest';
import { evaluateRowCondition, findRowStyle, validateDefinition } from '../src/index.js';
import { copy, fixedRowsDefinition, flowDefinition } from './fixtures.js';

describe('findRowStyle', () => {
  const styles = [
    { when: { field: 'amount', greaterThan: 100 }, color: '#c62828' },
    { when: { field: 'name', equals: '小計' }, bold: true },
  ];

  it('上から順に確かめ、最初に満たした書式を返す', () => {
    expect(findRowStyle(styles, { name: '小計', amount: 500 })).toBe(styles[0]);
    expect(findRowStyle(styles, { name: '小計', amount: 50 })).toBe(styles[1]);
  });

  it('どれも満たさないとき、書式がないときは undefined', () => {
    expect(findRowStyle(styles, { name: '部品', amount: 1 })).toBeUndefined();
    expect(findRowStyle(undefined, { name: '部品' })).toBeUndefined();
  });
});

describe('evaluateRowCondition', () => {
  it('field を一覧の行の項目名として読む（$ で始まる参照は値にならない）', () => {
    expect(evaluateRowCondition({ field: 'name', equals: 'A' }, { name: 'A' })).toBe(true);
    expect(evaluateRowCondition({ field: '$record.number', isEmpty: true }, { name: 'A' })).toBe(
      true,
    );
  });
});

describe('行の書式（rowStyles）の検証', () => {
  function tableIssues(rowStyles: unknown) {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.body.children[1].rowStyles = rowStyles;
    return validateDefinition(definition).issues.map(({ code, path }) => ({ code, path }));
  }

  function fixedTableIssues(rowStyles: unknown) {
    const definition = copy(fixedRowsDefinition) as Record<string, any>;
    definition.body.children[1].rowStyles = rowStyles;
    return validateDefinition(definition).issues.map(({ code, path }) => ({ code, path }));
  }

  it('一覧の項目を条件にした書式は検証に通る', () => {
    const rowStyles = [
      { when: { field: 'amount', greaterThan: 0 }, fill: '#fff3c4', bold: true },
      { when: { not: { field: 'name', isEmpty: true } }, color: '#c62828' },
    ];
    expect(tableIssues(rowStyles)).toEqual([]);
    expect(fixedTableIssues(rowStyles)).toEqual([]);
  });

  it('一覧にない項目は reference.unknown_list_field（入れ子の場所で知らせる）', () => {
    expect(tableIssues([{ when: { any: [{ field: 'missing', equals: 1 }] }, bold: true }])).toEqual(
      [
        {
          code: 'reference.unknown_list_field',
          path: '/body/children/1/rowStyles/0/when/any/0/field',
        },
      ],
    );
    expect(fixedTableIssues([{ when: { field: 'missing', equals: 1 }, bold: true }])).toEqual([
      { code: 'reference.unknown_list_field', path: '/body/children/1/rowStyles/0/when/field' },
    ]);
  });

  it('$ で始まる参照（帳票の値・ページの値）は reference.invalid_syntax', () => {
    expect(tableIssues([{ when: { field: 'title', equals: 'A' }, bold: true }])).toEqual([
      { code: 'reference.unknown_list_field', path: '/body/children/1/rowStyles/0/when/field' },
    ]);
    expect(tableIssues([{ when: { field: '$page.number', equals: 1 }, bold: true }])).toEqual([
      { code: 'reference.invalid_syntax', path: '/body/children/1/rowStyles/0/when/field' },
    ]);
  });

  it('条件の形の誤りは schema.exactly_one_of', () => {
    expect(tableIssues([{ when: { field: 'name' }, bold: true }])).toEqual([
      { code: 'schema.exactly_one_of', path: '/body/children/1/rowStyles/0/when' },
    ]);
  });

  it('when は必須で、知らない項目は書けない', () => {
    expect(tableIssues([{ bold: true }])).toEqual([
      { code: 'schema.invalid', path: '/body/children/1/rowStyles/0/when' },
    ]);
    expect(tableIssues([{ when: { field: 'name', equals: 'A' }, italic: true }])).toEqual([
      { code: 'schema.invalid', path: '/body/children/1/rowStyles/0' },
    ]);
  });
});
