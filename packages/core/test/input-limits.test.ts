import { describe, expect, it } from 'vitest';
import { MAX_LIST_ROWS } from '../src/definition/inputs.js';
import { validateDefinition } from '../src/index.js';
import { copy, labelDefinition } from './fixtures.js';

describe('inputs の上限・下限の検証', () => {
  function issuesOf(mutate: (definition: Record<string, any>) => void) {
    const definition = copy(labelDefinition) as Record<string, any>;
    mutate(definition);
    return validateDefinition(definition).issues.map(({ code, path }) => ({ code, path }));
  }

  it('文字の項目に maxLength、数値の項目に min・max、一覧に maxRows を書ける', () => {
    expect(
      issuesOf((definition) => {
        definition.inputs.values.code.maxLength = 20;
        definition.inputs.values.quantity.min = 0;
        definition.inputs.values.quantity.max = 99999;
        definition.inputs.lists = { lines: { fields: {}, maxRows: 50 } };
      }),
    ).toEqual([]);
  });

  it('maxRows は MAX_LIST_ROWS まで（試験データの生成がその行数を作り、Java の int にも収まる）', () => {
    expect(
      issuesOf((definition) => {
        definition.inputs.lists = { lines: { fields: {}, maxRows: MAX_LIST_ROWS } };
      }),
    ).toEqual([]);
    expect(
      issuesOf((definition) => {
        definition.inputs.lists = { lines: { fields: {}, maxRows: 2147483648 } };
      }),
    ).toEqual([{ code: 'schema.invalid', path: '/inputs/lists/lines/maxRows' }]);
  });

  it('数値の項目の min は max 以下にする（どの値も範囲に入らない仕様を誤りにする）', () => {
    expect(
      issuesOf((definition) => {
        definition.inputs.values.quantity.min = 10;
        definition.inputs.values.quantity.max = 5;
      }),
    ).toEqual([{ code: 'schema.invalid', path: '/inputs/values/quantity/min' }]);
    expect(
      issuesOf((definition) => {
        definition.inputs.lists = {
          lines: { fields: { amount: { type: 'number', min: 0.5, max: 0.25 } } },
        };
      }),
    ).toEqual([{ code: 'schema.invalid', path: '/inputs/lists/lines/fields/amount/min' }]);
    expect(
      issuesOf((definition) => {
        definition.inputs.values.quantity.min = 5;
        definition.inputs.values.quantity.max = 5;
      }),
    ).toEqual([]);
  });

  it('型に合わない上限・下限は書けない', () => {
    expect(
      issuesOf((definition) => {
        definition.inputs.values.quantity.maxLength = 5;
      }),
    ).toEqual([{ code: 'schema.invalid', path: '/inputs/values/quantity' }]);
    expect(
      issuesOf((definition) => {
        definition.inputs.values.issuedOn.max = 5;
      }),
    ).toEqual([{ code: 'schema.invalid', path: '/inputs/values/issuedOn' }]);
  });
});
