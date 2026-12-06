import { describe, expect, it } from 'vitest';
import { validateDefinition, type Issue } from '../src/index.js';
import { copy, labelDefinition } from './fixtures.js';

/**
 * いくつかの形のどれか（union）に合わない値の知らせ方。以前は union の場所に「無効な入力」とだけ返していた。
 * Java の検証（SchemaValidator.checkUnion）と同じく、値の型に合う形のうち問題の最も少ない形の問題を返す。
 */

/** labelDefinition の1つ目の部品（text）に項目を足して検証する。 */
function issuesOf(patch: object): readonly Issue[] {
  const definition = copy(labelDefinition) as Record<string, any>;
  Object.assign(definition.body.children[0], patch);
  return validateDefinition(definition).issues;
}

function summary(issues: readonly Issue[]): string[] {
  return issues.map((issue) => `${issue.code} ${issue.path}`);
}

const TEXT = '/body/children/0';

describe('union の問題', () => {
  it.each([
    [{ format: { type: 'nmber' } }, `${TEXT}/format/type`],
    [{ format: { type: 'number', grouping: 'yes' } }, `${TEXT}/format/grouping`],
    [{ format: { type: 'date' } }, `${TEXT}/format/pattern`],
    [{ format: 123 }, `${TEXT}/format`],
    [{ format: '1abc' }, `${TEXT}/format`],
    [{ rotateDeg: 45 }, `${TEXT}/rotateDeg`],
    [{ rotateDeg: '90' }, `${TEXT}/rotateDeg`],
    [{ when: { field: 'code', equals: [1] } }, `${TEXT}/when/equals`],
    [{ when: { field: 'code', in: [{}] } }, `${TEXT}/when/in/0`],
  ])('%j は、合う形の問題の場所を知らせる', (patch, path) => {
    const issues = issuesOf(patch);
    expect(summary(issues)).toEqual([`schema.invalid ${path}`]);
    expect(issues[0]?.message).not.toBe('無効な入力');
  });

  it('書式の type の誤りには、使える type を示す', () => {
    expect(issuesOf({ format: { type: 'nmber' } })[0]?.message).toBe(
      'type には number、date、text、map のいずれかを指定してください',
    );
  });

  it('決まった値のどれかにする項目には、使える値を示す', () => {
    expect(issuesOf({ rotateDeg: 45 })[0]?.message).toBe(
      '次のどれかにしてください：0・90・180・270（数値 45 が書かれています）',
    );
  });

  it('どの形の型にも合わないときは、使える型を示す', () => {
    expect(issuesOf({ when: { field: 'code', equals: [1] } })[0]?.message).toBe(
      '次の型のどれかにしてください：文字列・数値・true か false・null（配列が書かれています）',
    );
    expect(issuesOf({ format: 123 })[0]?.message).toBe(
      '次の型のどれかにしてください：オブジェクト（{ }）・文字列（数値 123 が書かれています）',
    );
  });
});
