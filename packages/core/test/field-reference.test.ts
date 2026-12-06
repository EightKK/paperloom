import { describe, expect, it } from 'vitest';
import { parseFieldReference } from '../src/index.js';

describe('parseFieldReference', () => {
  it.each([
    ['itemCode', { kind: 'value', key: 'itemCode' }],
    ['$page.number', { kind: 'pageNumber' }],
    ['$page.count', { kind: 'pageCount' }],
    ['$page.sum.amount', { kind: 'pageSum', field: 'amount' }],
    ['$page.carriedSum.amount', { kind: 'pageCarriedSum', field: 'amount' }],
    ['$list.lines.count', { kind: 'listCount', list: 'lines' }],
    ['$list.lines.sum.amount', { kind: 'listSum', list: 'lines', field: 'amount' }],
    ['$record.number', { kind: 'recordNumber' }],
    ['$record.count', { kind: 'recordCount' }],
    ['$text.honorific', { kind: 'text', name: 'honorific' }],
  ])('%s を解釈する', (text, expected) => {
    expect(parseFieldReference(text)).toEqual(expected);
  });

  it.each([
    '',
    'a.b',
    '$page',
    '$page.sum',
    '$page.total',
    '$list.lines',
    '$other.value',
    '1abc',
    '$text',
    '$text.a.b',
  ])('%s は文法に合わない', (text) => {
    expect(parseFieldReference(text)).toBeUndefined();
  });
});
