import { describe, expect, it } from 'vitest';
import {
  formatValue,
  ownValue,
  paginate,
  resolveFieldValue,
  resolveLabel,
  resolveFormat,
  validateDefinition,
  validateRecords,
  type FormDefinition,
  type RenderScope,
} from '../src/index.js';
import { labelDefinition } from './fixtures.js';

/**
 * toString・constructor・valueOf のような名前は、項目名・一覧名・文言の名前として書ける（英字で始まる名前）。
 * 辞書（オブジェクト）を引くときに Object.prototype の関数を値として拾わないことを確かめる。
 */
function defineWith(patch: Record<string, unknown>): FormDefinition {
  const result = validateDefinition({ ...structuredClone(labelDefinition), ...patch });
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

function summary(issues: readonly { code: string; path: string }[]): string[] {
  return issues.map((issue) => `${issue.code} ${issue.path}`);
}

const scope: RenderScope = {
  values: {},
  lists: {},
  texts: {},
  record: { number: 1, count: 1 },
  copy: undefined,
  page: undefined,
};

describe('Object.prototype の名前', () => {
  it('ownValue は自分が持つキーの値だけを返す', () => {
    expect(ownValue({}, 'toString')).toBeUndefined();
    expect(ownValue({ toString: 'x' }, 'toString')).toBe('x');
    expect(ownValue(undefined, 'a')).toBeUndefined();
  });

  it('印字データで省略した一覧 toString を検証できる', () => {
    const definition = defineWith({
      inputs: { values: {}, lists: { toString: { fields: { x: { type: 'string' } } } } },
      body: { type: 'box', children: [] },
    });
    expect(summary(validateRecords(definition, { values: {} }).issues)).toEqual([]);
  });

  it('省略した必須の項目 constructor は missing_required になる', () => {
    const definition = defineWith({
      inputs: { values: { constructor: { type: 'string', required: true } } },
      body: { type: 'box', children: [] },
    });
    expect(summary(validateRecords(definition, { values: {} }).issues)).toEqual([
      'data.missing_required /values/constructor',
    ]);
  });

  it('inputs にない項目 valueOf は unknown_field の警告になる', () => {
    const definition = defineWith({ inputs: { values: {} }, body: { type: 'box', children: [] } });
    expect(summary(validateRecords(definition, { values: { valueOf: 'x' } }).issues)).toEqual([
      'data.unknown_field /values/valueOf',
    ]);
  });

  it('対応表にない toString は fallback にする', () => {
    expect(
      formatValue('toString', { format: { type: 'map', entries: { A: 'a' }, fallback: '?' } }),
    ).toBe('?');
  });

  it('texts にない $text.toString は reference.unknown_text になる', () => {
    const result = validateDefinition({
      ...structuredClone(labelDefinition),
      texts: {},
      body: {
        type: 'box',
        children: [
          { type: 'text', field: '$text.toString', xMm: 0, yMm: 0, widthMm: 10, heightMm: 5 },
        ],
      },
    });
    expect(summary(result.issues)).toContain('reference.unknown_text /body/children/0/field');
  });

  it('inputs にない項目 constructor は reference.unknown_field になる', () => {
    const result = validateDefinition({
      ...structuredClone(labelDefinition),
      inputs: { values: {} },
      body: {
        type: 'box',
        children: [
          { type: 'text', field: 'constructor', xMm: 0, yMm: 0, widthMm: 10, heightMm: 5 },
        ],
      },
    });
    expect(summary(result.issues)).toContain('reference.unknown_field /body/children/0/field');
  });

  it('formats にない名前 toString の書式は見つからない', () => {
    expect(resolveFormat('toString', {})).toBeUndefined();
  });

  it('値の参照は、持っていない名前を null にする', () => {
    expect(resolveFieldValue('toString', scope)).toBeNull();
    expect(resolveFieldValue('$text.valueOf', scope)).toBeNull();
    expect(resolveFieldValue('$list.toString.count', scope)).toBe(0);
    expect(resolveFieldValue('$list.toString.sum.x', scope)).toBe(0);
    expect(resolveLabel('$text.toString', {})).toBe('');
  });

  it('印字データにない一覧 toString で固定行数のページに分けられる', () => {
    const definition = defineWith({
      pagination: { mode: 'fixedRows', list: 'toString', rowsPerPage: 5 },
      inputs: { values: {}, lists: { toString: { fields: { x: { type: 'string' } } } } },
      body: {
        type: 'box',
        children: [
          {
            type: 'fixedTable',
            source: 'toString',
            xMm: 0,
            yMm: 0,
            rowHeightMm: 5,
            columns: [{ header: 'x', field: 'x', widthMm: 60 }],
          },
        ],
      },
    });
    expect(paginate(definition, [{ values: {} }])).toHaveLength(1);
  });
});
