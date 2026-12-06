import { describe, expect, it } from 'vitest';
import { validateDefinition, validateRecords, type FormDefinition } from '../src/index.js';
import { flowDefinition, labelDefinition } from './fixtures.js';

function definitionOf(input: unknown): FormDefinition {
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

describe('validateRecords', () => {
  it('1件のデータを配列にそろえて返す', () => {
    const result = validateRecords(definitionOf(labelDefinition), { values: { code: 'A' } });
    expect(result).toEqual({ ok: true, value: [{ values: { code: 'A' } }], issues: [] });
  });

  it('配列で渡したときは、何件目かを場所に含める', () => {
    const result = validateRecords(definitionOf(labelDefinition), [
      { values: { code: 'A' } },
      { values: { quantity: 1 } },
    ]);
    expect(result.ok).toBe(false);
    expect(result.issues.map((issue) => issue.path)).toEqual(['/1/values/code']);
  });

  it('日付は実在する YYYY-MM-DD だけを認める', () => {
    const definition = definitionOf(labelDefinition);
    expect(validateRecords(definition, { values: { code: 'A', issuedOn: '2026-12-04' } }).ok).toBe(
      true,
    );
    expect(validateRecords(definition, { values: { code: 'A', issuedOn: '2026-02-30' } }).ok).toBe(
      false,
    );
  });

  it('一覧の行の項目も検証する', () => {
    const result = validateRecords(definitionOf(flowDefinition), {
      lists: {
        lines: [
          { name: 'A', amount: 1 },
          { name: 'B', amount: '2' },
        ],
      },
    });
    expect(result.issues).toMatchObject([
      { code: 'data.type_mismatch', path: '/lists/lines/1/amount' },
    ]);
  });

  it('警告だけなら ok: true を返す', () => {
    const result = validateRecords(definitionOf(labelDefinition), {
      values: { code: 'A', note: 'x' },
    });
    expect(result.ok).toBe(true);
    expect(result.issues).toMatchObject([{ severity: 'warning', code: 'data.unknown_field' }]);
  });
});
