import { describe, expect, it } from 'vitest';
import {
  paginate,
  resolveFieldValue,
  resolveLabel,
  textNameOf,
  validateDefinition,
  type FormDefinition,
} from '../src/index.js';
import { copy, flowDefinition, labelDefinition } from './fixtures.js';

/** 帳票定義の先頭に置いた書式と文言を、部品から名前で参照できることを確かめる。 */
function withSettings(): Record<string, any> {
  const definition = copy(labelDefinition) as Record<string, any>;
  definition.formats = {
    qty: { type: 'number', negative: 'triangle' },
    day: { type: 'date', pattern: 'yyyy/MM/dd' },
  };
  definition.texts = { honorific: '御中' };
  definition.body.children.push(
    { type: 'text', field: 'quantity', format: 'qty', xMm: 0, yMm: 32, widthMm: 20, heightMm: 4 },
    { type: 'text', field: 'issuedOn', format: 'day', xMm: 20, yMm: 32, widthMm: 20, heightMm: 4 },
    { type: 'text', field: '$text.honorific', xMm: 40, yMm: 32, widthMm: 20, heightMm: 4 },
  );
  return definition;
}

describe('名前付きの書式と文言', () => {
  it('参照が正しければ問題がない', () => {
    expect(validateDefinition(withSettings()).issues).toEqual([]);
  });

  it('$text.名前 で文言を取り出せる', () => {
    const result = validateDefinition(withSettings());
    if (!result.ok) throw new Error('定義が不正です');
    const [page] = paginate(result.value as FormDefinition, [{ values: { code: 'A' } }]);
    expect(resolveFieldValue('$text.honorific', page!.scope)).toBe('御中');
  });

  it('文字の書式（text・map）は、どの型の値にも使える', () => {
    const definition = withSettings();
    definition.formats.qty = { type: 'text', padStart: { length: 6 } };
    expect(validateDefinition(definition).issues).toEqual([]);
  });
});

describe('表の列の見出しの $text', () => {
  it('resolveLabel は $text.名前 を texts の文言にし、それ以外はそのまま返す', () => {
    expect(resolveLabel('$text.colQty', { colQty: 'Qty' })).toBe('Qty');
    expect(resolveLabel('$text.missing', {})).toBe('');
    expect(resolveLabel('数量', { colQty: 'Qty' })).toBe('数量');
  });

  it('textNameOf は $text.名前 の名前だけを返し、参照の文法に合わないものは文言として扱う', () => {
    expect(textNameOf('$text.colQty')).toBe('colQty');
    expect(textNameOf('$text.col_2')).toBe('col_2');
    for (const label of [
      '数量',
      '$text',
      '$text.',
      '$text.a.b',
      '$text.1a',
      '$Text.a',
      '$page.number',
    ]) {
      expect(textNameOf(label)).toBeUndefined();
    }
  });

  it('見出しの $text が texts になければ reference.unknown_text', () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.body.children[1].columns[0].header = '$text.colName';
    const issues = validateDefinition(definition).issues;
    expect(issues.map(({ code, path }) => ({ code, path }))).toEqual([
      { code: 'reference.unknown_text', path: '/body/children/1/columns/0/header' },
    ]);
    definition.texts = { colName: 'Name' };
    expect(validateDefinition(definition).issues).toEqual([]);
  });
});
