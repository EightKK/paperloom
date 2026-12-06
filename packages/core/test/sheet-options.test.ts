import { describe, expect, it } from 'vitest';
import {
  paginate,
  parseFieldReference,
  resolveFieldValue,
  validateDefinition,
  type FormDefinition,
  type RenderScope,
} from '../src/index.js';
import { copy, fixedRowsDefinition, labelDefinition, labelSheetDefinition } from './fixtures.js';

/** 下地・透かし・部数（複写式）と、縦書き・回転の項目。 */

function validated(input: object): FormDefinition {
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

const COPIES = [
  { id: 'customer', label: '納品書（控）' },
  { id: 'receipt', label: '受領書' },
];

describe('copies（複写式）', () => {
  it('1件を部の数だけ続けて描き、部ごとに $copy の値が決まる', () => {
    const definition = validated({ ...copy(labelDefinition), copies: COPIES });
    const pages = paginate(definition, [{ values: { code: 'A' } }, { values: { code: 'B' } }]);
    expect(pages.map((page) => page.key)).toEqual(['c1-1-1', 'c2-1-1', 'c1-2-1', 'c2-2-1']);
    const second = pages[1]?.scope as RenderScope;
    expect(resolveFieldValue('$copy.label', second)).toBe('受領書');
    expect(resolveFieldValue('$copy.id', second)).toBe('receipt');
    expect(resolveFieldValue('$copy.number', second)).toBe(2);
    expect(resolveFieldValue('$copy.count', second)).toBe(2);
    expect(resolveFieldValue('$record.number', second)).toBe(1);
  });

  it('fixedRows では部ごとに全ページを描き、ページ番号は部ごとに数える', () => {
    const definition = validated({ ...copy(fixedRowsDefinition), copies: COPIES });
    const rows = Array.from({ length: 7 }, (_, index) => ({ name: `行${index}`, amount: 1 }));
    const pages = paginate(definition, [{ values: { title: 'T' }, lists: { lines: rows } }]);
    const numbers = pages.map((page) => [page.scope.copy?.number, page.scope.page?.number]);
    expect(numbers.length).toBe(4);
    expect(numbers).toEqual([
      [1, 1],
      [1, 2],
      [2, 1],
      [2, 2],
    ]);
  });

  it('labelSheet では部ごとに1面を使う', () => {
    const definition = validated({ ...copy(labelSheetDefinition), copies: COPIES });
    const pages = paginate(definition, [{ values: { code: 'A' } }, { values: { code: 'B' } }]);
    const labels = pages.flatMap((page) => page.labels ?? []);
    expect(labels.map((label) => label.key)).toEqual(['c1-1', 'c2-1', 'c1-2', 'c2-2']);
  });

  it('copies がない帳票では $copy の参照をエラーにする', () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.body.children[0].field = '$copy.number';
    const result = validateDefinition(definition);
    expect(result.issues.map((issue) => issue.code)).toContain(
      'reference.copy_value_not_available',
    );
  });

  it('部の id の重複をエラーにする', () => {
    const result = validateDefinition({ ...copy(labelDefinition), copies: [COPIES[0], COPIES[0]] });
    expect(result.issues).toContainEqual(
      expect.objectContaining({ code: 'reference.duplicate_id', path: '/copies/1/id' }),
    );
  });

  it('$copy の参照を解釈する', () => {
    expect(parseFieldReference('$copy.label')).toEqual({ kind: 'copyLabel' });
    expect(parseFieldReference('$copy.page')).toBeUndefined();
  });
});

describe('background・watermark', () => {
  it('下地と透かしを書いた帳票を受け付ける', () => {
    const result = validateDefinition({
      ...copy(labelDefinition),
      background: { src: 'forms/base.svg', print: false, opacity: 0.6 },
      watermark: { text: '再発行', when: { field: 'quantity', greaterThan: 0 } },
    });
    expect(result.ok).toBe(true);
  });

  it('透かしの field と when の参照を確かめる', () => {
    const result = validateDefinition({
      ...copy(labelDefinition),
      watermark: { field: 'missing', when: { field: 'unknown', isEmpty: false } },
    });
    expect(result.issues.map((issue) => issue.path)).toEqual([
      '/watermark/when/field',
      '/watermark/field',
    ]);
  });

  it('透かしは text と field のどちらか1つ', () => {
    const result = validateDefinition({ ...copy(labelDefinition), watermark: { fontPt: 40 } });
    expect(result.issues.map((issue) => issue.code)).toContain('schema.exactly_one_of');
  });
});

describe('縦書き・回転', () => {
  it('縦書きと回転には幅と高さが要る', () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.body = {
      type: 'box',
      children: [
        {
          type: 'stack',
          xMm: 0,
          yMm: 0,
          widthMm: 60,
          heightMm: 30,
          children: [
            { type: 'text', text: '縦', writingMode: 'vertical', widthMm: 8 },
            { type: 'text', text: '回転', rotateDeg: 90, heightMm: 6 },
          ],
        },
      ],
    };
    const result = validateDefinition(definition);
    expect(result.issues.map((issue) => [issue.code, issue.path])).toEqual([
      ['layout.size_required', '/body/children/0/children/0'],
      ['layout.size_required', '/body/children/0/children/1'],
    ]);
  });

  it('box の中の縦書き・回転は受け付ける', () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    Object.assign(definition.body.children[0], {
      writingMode: 'vertical',
      textOrientation: 'upright',
    });
    Object.assign(definition.body.children[1], { rotateDeg: 270, symbology: 'itf14' });
    expect(validateDefinition(definition).ok).toBe(true);
  });

  it('回す角度は 90 度単位', () => {
    const definition = copy(labelDefinition) as Record<string, any>;
    definition.body.children[0].rotateDeg = 45;
    expect(validateDefinition(definition).issues[0]?.code).toBe('schema.invalid');
  });
});
