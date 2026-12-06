import { describe, expect, it } from 'vitest';
import { parseFieldReference, referenceTypeOf, type FieldReference } from '../src/index.js';

/**
 * 参照が指す値の型。書式の種類と値の型の食い違い（format-type.test.ts）と、画面での参照の説明が使う。
 * Java の検証（FormatRule.referenceType）と同じに決める。
 */
const inputs = {
  values: {
    code: { type: 'string' as const },
    issuedOn: { type: 'date' as const },
    quantity: { type: 'number' as const },
  },
};

function typeOf(text: string) {
  return referenceTypeOf(parseFieldReference(text) as FieldReference, inputs);
}

describe('referenceTypeOf', () => {
  it.each([
    ['code', 'string'],
    ['issuedOn', 'date'],
    ['quantity', 'number'],
    ['$page.number', 'number'],
    ['$page.count', 'number'],
    ['$page.sum.amount', 'number'],
    ['$page.carriedSum.amount', 'number'],
    ['$list.lines.count', 'number'],
    ['$list.lines.sum.amount', 'number'],
    ['$record.number', 'number'],
    ['$record.count', 'number'],
    ['$copy.number', 'number'],
    ['$copy.count', 'number'],
    ['$text.honorific', 'string'],
    ['$copy.label', 'string'],
    ['$copy.id', 'string'],
  ])('%s は %s', (text, expected) => {
    expect(typeOf(text)).toBe(expected);
  });

  it('$page.isLast（真偽値）は型の決まった値として扱わない', () => {
    expect(typeOf('$page.isLast')).toBeUndefined();
  });

  it('inputs.values にない項目は、Object.prototype にある名前でも undefined', () => {
    expect(typeOf('missing')).toBeUndefined();
    expect(typeOf('toString')).toBeUndefined();
    expect(typeOf('constructor')).toBeUndefined();
  });
});
