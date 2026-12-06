import { describe, expect, it } from 'vitest';
import { validateDefinition } from '../src/index.js';
import { copy, fixedRowsDefinition, labelDefinition } from './fixtures.js';

describe('validateDefinition', () => {
  it('形が正しくなければ、意味の検証は行わない', () => {
    const definition = copy(labelDefinition) as Record<string, unknown>;
    definition.formatVersion = 2;
    const result = validateDefinition(definition);
    expect(result.ok).toBe(false);
    expect(result.issues.every((issue) => issue.code === 'schema.invalid')).toBe(true);
    expect(result.issues[0]?.path).toBe('/formatVersion');
  });

  it('仕様にない項目を知らせる', () => {
    const definition = copy(labelDefinition) as Record<string, unknown>;
    definition.colour = '#000000';
    expect(validateDefinition(definition).issues).toMatchObject([
      { code: 'schema.invalid', message: '仕様にない項目です：colour' },
    ]);
  });

  it('部品の type の誤りには、使える type を示す', () => {
    const definition = copy(labelDefinition);
    (definition.body.children as unknown[]).push({ type: 'circle' });
    const [issue] = validateDefinition(definition).issues;
    expect(issue?.path).toBe('/body/children/3/type');
    expect(issue?.message).toContain('box、stack、row、text');
  });

  it('入れ子の box でも、はみ出しを確かめる', () => {
    const definition = copy(labelDefinition);
    (definition.body.children as unknown[]).push({
      type: 'box',
      xMm: 40,
      yMm: 20,
      widthMm: 20,
      heightMm: 10,
      children: [{ type: 'text', text: 'A', xMm: 15, yMm: 0, widthMm: 10, heightMm: 5 }],
    });
    expect(validateDefinition(definition).issues).toMatchObject([
      { code: 'layout.out_of_bounds', path: '/body/children/3/children/0' },
    ]);
  });

  it('固定行数の表は、1ページの行数を含めた高さで確かめる', () => {
    const definition = copy(fixedRowsDefinition);
    definition.pagination.rowsPerPage = 20;
    expect(validateDefinition(definition).issues.map((issue) => issue.code)).toContain(
      'layout.out_of_bounds',
    );
  });
});
