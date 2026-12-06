import { describe, expect, it } from 'vitest';
import {
  FONTS,
  fontFamilyOf,
  fontUsagesOf,
  resolveDefinition,
  validateDefinition,
  type FormDefinition,
} from '../src/index.js';
import { copy, flowDefinition, labelDefinition } from './fixtures.js';

describe('書体（font）', () => {
  it('fontFamilyOf は CSS の font-family の値を返す', () => {
    expect(fontFamilyOf('mincho')).toBe('"BIZ UDMincho", serif');
    expect(Object.keys(FONTS)).toEqual([
      'gothic',
      'mincho',
      'pgothic',
      'pmincho',
      'oldmincho',
      'rounded',
    ]);
  });

  it('一覧にない書体は形の検証で弾く', () => {
    const definition = { ...copy(labelDefinition), font: 'comic' };
    expect(validateDefinition(definition).issues.map((issue) => issue.path)).toContain('/font');
  });

  it('fontUsagesOf は書体ごとに最初に書いた場所を返す', () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.font = 'mincho';
    definition.body.children[0].font = 'rounded';
    definition.body.children[1].font = 'mincho';
    const result = validateDefinition(definition);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    expect(fontUsagesOf(result.value)).toEqual([
      { font: 'mincho', path: '/font' },
      { font: 'rounded', path: '/body/children/0/font' },
    ]);
  });

  it('派生定義で帳票全体の書体を変えられる', async () => {
    const base = { ...copy(labelDefinition), font: 'gothic' } as FormDefinition;
    const variant = {
      formatVersion: 1,
      id: 'labelEn',
      version: 1,
      title: 'Label',
      extends: './label.json',
      font: 'pgothic',
    };
    const result = await resolveDefinition(variant, async () => base);
    expect(result.ok && result.value.font).toBe('pgothic');
  });
});
