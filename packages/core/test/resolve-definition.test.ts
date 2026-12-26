import { describe, expect, it } from 'vitest';
import {
  applyVariant,
  resolveDefinition,
  validateDefinition,
  type FormDefinition,
} from '../src/index.js';
import { copy, labelDefinition } from './fixtures.js';

/** 書式と文言を持つ基の定義。labelDefinition の1つ目の部品を書式付きにする。 */
function baseDefinition(): Record<string, any> {
  const base = copy(labelDefinition) as Record<string, any>;
  base.formats = {
    quantity: { type: 'number' },
    code: { type: 'text', padStart: { length: 6 } },
  };
  base.texts = { honorific: '御中', unit: '個' };
  return base;
}

const variant = {
  formatVersion: 1,
  id: 'labelEn',
  version: 2,
  title: 'Label (English)',
  extends: './label-v1.json',
  formats: { quantity: { type: 'number', grouping: false } },
  texts: { unit: 'pcs' },
};

describe('resolveDefinition', () => {
  it('extends がなければ validateDefinition と同じ結果を返す', async () => {
    const loader = () => Promise.reject(new Error('呼ばれないはず'));
    expect(await resolveDefinition(labelDefinition, loader)).toEqual({
      ...validateDefinition(labelDefinition),
      ...{ parts: [], overrides: [] },
    });
  });

  it('基の定義に書式と文言を名前ごとに重ね、id・版・名前は派生定義のものにする', async () => {
    const references: string[] = [];
    const result = await resolveDefinition(variant, async (reference) => {
      references.push(reference);
      return baseDefinition();
    });
    expect(references).toEqual(['./label-v1.json']);
    expect(result.issues).toEqual([]);
    if (!result.ok) throw new Error('検証に通るはず');
    expect(result.value).toMatchObject({ id: 'labelEn', version: 2, title: 'Label (English)' });
    expect(result.value.formats).toEqual({
      quantity: { type: 'number', grouping: false },
      code: { type: 'text', padStart: { length: 6 } },
    });
    expect(result.value.texts).toEqual({ honorific: '御中', unit: 'pcs' });
    expect(result.value.body).toEqual(baseDefinition().body);
  });

  it('派生定義に本体（body）などは書けない', async () => {
    const result = await resolveDefinition({ ...variant, body: {} }, async () => baseDefinition());
    expect(result.ok).toBe(false);
    expect(result.issues.map((issue) => issue.message).join()).toContain('body');
  });

  it.each(['../shared/label.json', 'https://example.com/label.json', '/forms/label.json', 'label'])(
    'extends に「%s」は書けない',
    async (reference) => {
      const result = await resolveDefinition({ ...variant, extends: reference }, async () =>
        baseDefinition(),
      );
      expect(result.issues.map((issue) => issue.path)).toContain('/extends');
    },
  );

  it('書式を型の合わないものに変えると、重ねた後の検証で警告になる', async () => {
    const mismatched = { ...variant, formats: { quantity: { type: 'date', pattern: 'yyyy' } } };
    const base = baseDefinition();
    base.body.children.push({
      type: 'text',
      field: 'quantity',
      format: 'quantity',
      xMm: 2,
      yMm: 22,
      widthMm: 30,
      heightMm: 5,
    });
    const result = await resolveDefinition(mismatched, async () => base);
    expect(result.issues.map((issue) => issue.code)).toContain('reference.format_type_mismatch');
  });
});

describe('applyVariant', () => {
  it('派生定義に説明がなければ基の定義の説明を使い、$schema は引き継がない', () => {
    const base = { ...baseDefinition(), $schema: 'x.json', description: '基の説明' };
    const merged = applyVariant(base as FormDefinition, { ...variant } as never);
    expect(merged.description).toBe('基の説明');
    expect(merged.$schema).toBeUndefined();
  });
});
