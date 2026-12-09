import { SAFE_NUMBER_LIMIT } from '../../definition/form-data.js';
import type { FieldSpec } from '../../definition/inputs.js';
import { appendPointer, createError, type Issue } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';

/**
 * 印字データの仕様（inputs）のうち、スキーマ（項目ごとの形）では表せない決まりを確かめる。
 * - 数値の項目の min は max 以下。どの値も範囲に入らない仕様は、値のあるすべての印字データを
 *   data.out_of_range にしてしまい、試験データの生成（npm run sample-data）も範囲の外の値を作る
 * - 数値の項目の範囲は、印字データの数の範囲（±Number.MAX_SAFE_INTEGER）と重なる。重ならない仕様
 *   （min が上限より大きい、max が下限より小さい）は、必須の項目に入れられる値が1つもない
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
    if (spec.type !== 'number') return [];
    const { min, max } = spec;
    if (min !== undefined && max !== undefined && min > max) {
      return [
        createError(
          'schema.invalid',
          appendPointer(basePath, key, 'min'),
          `min（${min}）が max（${max}）より大きくなっています。min は max 以下にしてください`,
        ),
      ];
    }
    if (min !== undefined && min > SAFE_NUMBER_LIMIT) {
      return [
        createError(
          'schema.invalid',
          appendPointer(basePath, key, 'min'),
          `min（${min}）が印字データの数の上限（${SAFE_NUMBER_LIMIT}）を超えており、入れられる値がありません。min を上限以下にしてください`,
        ),
      ];
    }
    if (max !== undefined && max < -SAFE_NUMBER_LIMIT) {
      return [
        createError(
          'schema.invalid',
          appendPointer(basePath, key, 'max'),
          `max（${max}）が印字データの数の下限（${-SAFE_NUMBER_LIMIT}）より小さく、入れられる値がありません。max を下限以上にしてください`,
        ),
      ];
    }
    return [];
  });
}
