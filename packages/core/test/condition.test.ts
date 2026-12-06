import { describe, expect, it } from 'vitest';
import { evaluateCondition, validateDefinition, type RenderScope } from '../src/index.js';
import { copy, labelDefinition } from './fixtures.js';

const scope: RenderScope = {
  values: { status: '2', amount: 1200, note: '', shipDate: '2026-12-04', urgent: true },
  lists: {},
  texts: {},
  record: { number: 2, count: 3 },
  page: undefined,
};

describe('evaluateCondition', () => {
  it.each([
    [{ field: 'status', equals: 2 }, true],
    [{ field: 'status', notEquals: '2' }, false],
    [{ field: 'status', in: ['1', '2'] }, true],
    [{ field: 'status', notIn: ['1', '2'] }, false],
    [{ field: 'note', isEmpty: true }, true],
    [{ field: 'missing', isEmpty: true }, true],
    [{ field: 'amount', isEmpty: false }, true],
    [{ field: 'amount', greaterThan: 1000 }, true],
    [{ field: 'amount', lessOrEqual: 1000 }, false],
    [{ field: 'shipDate', greaterOrEqual: '2026-12-01' }, true],
    [{ field: 'missing', lessThan: 5 }, false],
    [{ field: 'missing', greaterOrEqual: 5 }, false],
    [{ field: 'urgent', equals: true }, true],
    [{ field: '$record.number', equals: 2 }, true],
    [
      {
        all: [
          { field: 'status', equals: '2' },
          { field: 'note', isEmpty: false },
        ],
      },
      false,
    ],
    [
      {
        any: [
          { field: 'status', equals: '9' },
          { field: 'amount', greaterThan: 0 },
        ],
      },
      true,
    ],
    [{ not: { field: 'note', isEmpty: true } }, false],
  ])('%j → %s', (condition, expected) => {
    expect(evaluateCondition(condition, scope)).toBe(expected);
  });
});

describe('when の検証', () => {
  function issuesOf(when: unknown) {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.body.children[0].when = when;
    return validateDefinition(definition).issues.map(({ code, path }) => ({ code, path }));
  }

  it('正しい条件は検証に通る', () => {
    expect(
      issuesOf({
        any: [{ field: 'quantity', greaterThan: 0 }, { not: { field: 'code', isEmpty: true } }],
      }),
    ).toEqual([]);
  });

  it('演算が2つ、または field がないと schema.exactly_one_of', () => {
    expect(issuesOf({ field: 'code', equals: 'A', isEmpty: false })).toEqual([
      { code: 'schema.exactly_one_of', path: '/body/children/0/when' },
    ]);
    expect(issuesOf({ all: [{ equals: 'A' }] })).toEqual([
      { code: 'schema.exactly_one_of', path: '/body/children/0/when/all/0' },
    ]);
  });

  it('inputs にない項目は reference.unknown_field（入れ子の場所で知らせる）', () => {
    expect(issuesOf({ not: { field: 'unknownField', equals: 1 } })).toEqual([
      { code: 'reference.unknown_field', path: '/body/children/0/when/not/field' },
    ]);
  });
});
