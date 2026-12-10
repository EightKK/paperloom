import type { ScalarValue } from '../definition/form-data.js';
import type { FieldSpec, FieldType } from '../definition/inputs.js';
import { parseIsoDate, parseIsoDateTime, parseIsoTime } from '../values/iso-date.js';
import { ownValue } from '../values/own-value.js';
import { appendPointer, createError, createWarning, type Issue } from './issue.js';

/**
 * 印字データの項目（values と、一覧の1行）を、inputs の項目の仕様（型・必須・上限と下限）に照らして確かめる。
 * 一覧の行の数と、仕様にない一覧は validate-data.ts で確かめる。
 */

const TYPE_NAMES: Readonly<Record<FieldType, string>> = {
  string: '文字列',
  number: '数値',
  date: 'YYYY-MM-DD 形式の日付の文字列',
  datetime: 'YYYY-MM-DDTHH:mm か YYYY-MM-DDTHH:mm:ss 形式の日時の文字列（時差を付けない）',
  time: 'HH:mm か HH:mm:ss 形式の時刻の文字列',
};

/**
 * 項目を確かめる。項目名は印字データのキーで / や ~ も書けるので、場所は JSON Pointer の規則で書く。
 *
 * @param specs inputs の項目の仕様（inputs.values か、一覧の fields）
 * @param values 印字データの項目（values か、一覧の1行）
 * @param basePath values か一覧の1行への JSON Pointer
 * @example checkFields(definition.inputs.values ?? {}, data.values ?? {}, '/values')
 */
export function checkFields(
  specs: Readonly<Record<string, FieldSpec>>,
  values: Readonly<Record<string, ScalarValue>>,
  basePath: string,
): Issue[] {
  const unknown = Object.keys(values)
    .filter((key) => ownValue(specs, key) === undefined)
    .map((key) =>
      createWarning(
        'data.unknown_field',
        appendPointer(basePath, key),
        `項目「${key}」は帳票の inputs にありません`,
      ),
    );
  const checked = Object.entries(specs).flatMap(([key, spec]) =>
    checkValue(spec, ownValue(values, key), appendPointer(basePath, key), key),
  );
  return [...unknown, ...checked];
}

function checkValue(
  spec: FieldSpec,
  value: ScalarValue | undefined,
  path: string,
  key: string,
): Issue[] {
  const name = spec.label === undefined ? key : `${spec.label}（${key}）`;
  if (value === undefined || value === null || value === '') {
    return spec.required === true
      ? [createError('data.missing_required', path, `必須の項目「${name}」に値がありません`)]
      : [];
  }
  if (matchesType(value, spec.type)) {
    return checkLimits(spec, value, path, name);
  }
  return [
    createError(
      'data.type_mismatch',
      path,
      `項目「${name}」には${TYPE_NAMES[spec.type]}を指定してください（値：${JSON.stringify(value)}）`,
    ),
  ];
}

/** inputs の上限・下限（文字数・数値の範囲）。型が合っている値だけを確かめる。 */
function checkLimits(
  spec: FieldSpec,
  value: string | number | boolean,
  path: string,
  name: string,
): Issue[] {
  if (spec.type === 'string' && typeof value === 'string' && spec.maxLength !== undefined) {
    const length = [...value].length;
    return length > spec.maxLength
      ? [
          createError(
            'data.too_long',
            path,
            `項目「${name}」が長すぎます（${length} 文字。上限は ${spec.maxLength} 文字）`,
          ),
        ]
      : [];
  }
  if (spec.type === 'number' && typeof value === 'number') {
    const isBelow = spec.min !== undefined && value < spec.min;
    const isAbove = spec.max !== undefined && value > spec.max;
    return isBelow || isAbove
      ? [
          createError(
            'data.out_of_range',
            path,
            `項目「${name}」の値 ${value} が範囲（${spec.min ?? ''}〜${spec.max ?? ''}）の外です`,
          ),
        ]
      : [];
  }
  return [];
}

function matchesType(value: string | number | boolean, type: FieldType): boolean {
  switch (type) {
    case 'string':
      return typeof value === 'string';
    case 'number':
      return typeof value === 'number' && Number.isFinite(value);
    case 'date':
      return typeof value === 'string' && parseIsoDate(value) !== undefined;
    case 'datetime':
      return typeof value === 'string' && parseIsoDateTime(value) !== undefined;
    case 'time':
      return typeof value === 'string' && parseIsoTime(value) !== undefined;
  }
}
