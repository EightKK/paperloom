import { describe, expect, it } from 'vitest';
import { resolveDefinition, validateDefinition } from '../src/index.js';
import { copy, labelDefinition } from './fixtures.js';

/**
 * 入れ子の深さの上限（100 段）。JSON の入れ子（オブジェクトと配列）が深すぎると、zod の検証が
 * 呼び出しの深さの上限を超えて RangeError を投げていた。検証は例外を投げず、Issue で返す。
 */

/** labelDefinition の body の中に、box を count 段入れ子にする。最も内側の box の children に innermost を置く。 */
function nestedBoxes(count: number, innermost: readonly object[] = []): Record<string, any> {
  const definition = copy(labelDefinition) as Record<string, any>;
  let children: object[] = definition.body.children;
  for (let index = 0; index < count; index++) {
    const box = { type: 'box', xMm: 0, yMm: 0, widthMm: 10, heightMm: 10, children: [] };
    children.push(box);
    children = box.children;
  }
  children.push(...innermost);
  return definition;
}

/** nestedBoxes の、box を count 段たどった場所。1段目は body の4つ目の部品。 */
function boxPath(count: number): string {
  return `/body/children/3${'/children/0'.repeat(count - 1)}`;
}

const text = { type: 'text', text: 'A', xMm: 0, yMm: 0, widthMm: 5, heightMm: 5 };

describe('入れ子の深さ', () => {
  it('ちょうど 100 段までは検証できる', () => {
    // 帳票定義が1段目、body が2段目、box を k 段入れ子にすると k 段目の box は 2k+2 段目、その children は 2k+3 段目。
    // 48 段目の box の children（99 段目）に置いた text が 100 段目になる。
    expect(validateDefinition(nestedBoxes(48, [text])).issues).toEqual([]);
  });

  it('100 段を超えると、最初に深すぎた場所を schema.invalid で1件だけ知らせる', () => {
    const definition = nestedBoxes(48, [{ ...text, when: { field: 'code', isEmpty: false } }]);
    expect(validateDefinition(definition)).toEqual({
      ok: false,
      issues: [
        {
          severity: 'error',
          code: 'schema.invalid',
          path: `${boxPath(48)}/children/0/when`,
          message: '入れ子が深すぎます（100 段まで）',
        },
      ],
    });
  });

  it.each([600, 20000])('%i 段の box でも例外を投げない', (count) => {
    const result = validateDefinition(nestedBoxes(count));
    expect(result.issues).toMatchObject([
      { code: 'schema.invalid', path: `${boxPath(49)}/children` },
    ]);
  });

  it('派生定義も、形を確かめる前に入れ子の深さを確かめる', async () => {
    let deep: unknown = 'x';
    for (let index = 0; index < 200; index++) deep = [deep];
    const variant = {
      formatVersion: 1,
      id: 'labelEn',
      version: 1,
      title: 'Label',
      extends: './label-v1.json',
      texts: { title: deep },
    };
    const loader = () => Promise.reject(new Error('呼ばれないはず'));
    const result = await resolveDefinition(variant, loader);
    expect(result.issues).toMatchObject([
      { code: 'schema.invalid', path: `/texts/title${'/0'.repeat(98)}` },
    ]);
  });
});
