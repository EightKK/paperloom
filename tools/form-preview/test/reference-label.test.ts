import type { FormDefinition } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { listFieldLabelOf, referenceLabelOf } from '../src/inspect/reference-label.js';

/**
 * 名前は英字で始まれば何でも書けるので、toString・constructor のような名前の項目・一覧もある。
 * inputs を引くときに Object.prototype の関数を項目や一覧として拾わないことを確かめる（開発標準 5章）。
 */
const definition: Pick<FormDefinition, 'inputs' | 'texts'> = {
  inputs: {
    // constructor という名前のプロパティには TypeScript が文脈の型を当てず、'number' を string に広げるため as const を付ける。
    values: { constructor: { type: 'number' as const, label: '件数' } },
    lists: {
      lines: { label: '明細', fields: { amount: { type: 'number', label: '金額' } } },
    },
  },
  texts: {},
};

describe('Object.prototype にある名前の参照', () => {
  it('inputs にない一覧 toString の合計は、名前をそのまま使って表す', () => {
    expect(referenceLabelOf('$list.toString.sum.amount', definition)).toEqual({
      label: 'amountの合計（toString）',
      valueType: 'number',
    });
  });

  it('inputs にない一覧 valueOf の項目名は、項目名をそのまま返す', () => {
    expect(listFieldLabelOf(definition.inputs, 'amount', 'valueOf')).toBe('amount');
  });

  it('inputs にない項目 toString は、型の分からない項目として表す', () => {
    expect(referenceLabelOf('toString', definition)).toEqual({
      label: 'toString',
      valueType: undefined,
    });
  });

  it('inputs にある項目 constructor は、その項目の名前と型で表す', () => {
    expect(referenceLabelOf('constructor', definition)).toEqual({
      label: '件数',
      valueType: 'number',
    });
  });

  it('一覧の項目 hasOwnProperty がなければ、項目名をそのまま返す', () => {
    expect(listFieldLabelOf(definition.inputs, 'hasOwnProperty', 'lines')).toBe('hasOwnProperty');
    expect(listFieldLabelOf(definition.inputs, 'hasOwnProperty')).toBe('hasOwnProperty');
  });
});
