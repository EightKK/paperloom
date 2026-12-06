import { describe, expect, it } from 'vitest';
import { validateDefinition, type Issue } from '../src/index.js';
import { copy, labelDefinition } from './fixtures.js';

/**
 * 書式の種類と値の型の食い違い（reference.format_type_mismatch）。
 * 参照が指す値の型は、Java の検証（ReferenceRules）と同じに決める。
 */

/** 複写式の labelDefinition の1つ目の部品の field と format を書き換えて検証する。 */
function issuesOf(field: string, format: object): readonly Issue[] {
  const definition = copy(labelDefinition) as Record<string, any>;
  definition.copies = [
    { id: 'original', label: '正' },
    { id: 'copy', label: '控' },
  ];
  Object.assign(definition.body.children[0], { field, format });
  return validateDefinition(definition).issues;
}

function summary(issues: readonly Issue[]): string[] {
  return issues.map((issue) => `${issue.code} ${issue.path}`);
}

const NUMBER = { type: 'number' };
const DATE = { type: 'date', pattern: 'yyyy/MM/dd' };

describe('書式と値の型', () => {
  it.each([
    ['$copy.label', NUMBER],
    ['$copy.label', DATE],
    ['$copy.id', NUMBER],
    ['$copy.id', DATE],
  ])('%s は文字なので、数値・日付の書式を当てると知らせる', (field, format) => {
    expect(summary(issuesOf(field, format))).toEqual([
      'reference.format_type_mismatch /body/children/0/format',
    ]);
  });

  it.each(['$copy.number', '$copy.count'])('%s は数値なので、数値の書式を当てられる', (field) => {
    expect(issuesOf(field, NUMBER)).toEqual([]);
  });

  it('メッセージには、文字の値に使っていると書く', () => {
    expect(issuesOf('$copy.label', NUMBER)[0]?.message).toContain(
      'number の書式を string の値に使っています',
    );
  });
});
