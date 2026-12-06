import type { FieldSpec } from '../../definition/inputs.js';
import { appendPointer, createError, type Issue } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';

/**
 * 印字データの仕様（inputs）のうち、スキーマ（項目ごとの形）では表せない決まりを確かめる。
 * - 数値の項目の min は max 以下。どの値も範囲に入らない仕様は、値のあるすべての印字データを
 *   data.out_of_range にしてしまい、試験データの生成（npm run sample-data）も範囲の外の値を作る
 * 形の誤りとして schema.invalid で知らせる（Java の検証も同じ）。
 */
export const inputsRule: DefinitionRule = (definition) => {
  const { values = {}, lists = {} } = definition.inputs;
  return [
    ...checkFieldSpecs(values, '/inputs/values'),
    ...Object.entries(lists).flatMap(([name, list]) =>
      checkFieldSpecs(list.fields, appendPointer('/inputs/lists', name, 'fields')),
    ),
  ];
};

function checkFieldSpecs(specs: Readonly<Record<string, FieldSpec>>, basePath: string): Issue[] {
  return Object.entries(specs).flatMap(([key, spec]) => {
    if (spec.type !== 'number' || spec.min === undefined || spec.max === undefined) {
      return [];
    }
    if (spec.min <= spec.max) {
      return [];
    }
    return [
      createError(
        'schema.invalid',
        appendPointer(basePath, key, 'min'),
        `min（${spec.min}）が max（${spec.max}）より大きくなっています。min は max 以下にしてください`,
      ),
    ];
  });
}
