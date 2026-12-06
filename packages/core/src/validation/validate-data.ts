import {
  formDataSchema,
  type FormData,
  type Row,
  type ScalarValue,
} from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import type { FieldSpec, FieldType } from '../definition/inputs.js';
import { parseIsoDate } from '../values/iso-date.js';
import {
  appendPointer,
  createError,
  createWarning,
  hasErrors,
  type Issue,
  type ValidationResult,
} from './issue.js';
import { checkProtoKeyShapes } from './proto-keys.js';
import { parseWithSchema } from './schema-issues.js';
import { contentTargetsOf, type ContentTargets } from './content-targets.js';
import { checkRecordContent } from './record-content.js';
import { ownValue } from '../values/own-value.js';

const TYPE_NAMES: Readonly<Record<FieldType, string>> = {
  string: '文字列',
  number: '数値',
  date: 'YYYY-MM-DD 形式の日付の文字列',
};

/**
 * 印字データを、帳票定義の inputs に照らして検証する。
 * 1件のデータでも、まとめて印刷するデータの配列でも受け取れる。
 * あわせて、バーコードにできない値（data.barcode_invalid）と、書体にない文字（data.unsupported_character）を
 * 警告で知らせる。
 *
 * @returns エラーがなければ ok: true と、配列にそろえた印字データ
 *
 * @example
 * const result = validateRecords(definition, JSON.parse(text));
 * if (result.ok) render(definition, result.value);
 */
export function validateRecords(
  definition: FormDefinition,
  input: unknown,
): ValidationResult<FormData[]> {
  const isArray = Array.isArray(input);
  const items: readonly unknown[] = isArray ? input : [input];
  const targets = contentTargetsOf(definition);
  const results = items.map((item, index) =>
    validateRecord(definition, targets, item, isArray ? `/${index}` : ''),
  );
  const issues = results.flatMap((result) => result.issues);
  if (hasErrors(issues)) {
    return { ok: false, issues };
  }
  const records = results.flatMap((result) => (result.ok ? [result.value] : []));
  return { ok: true, value: records, issues };
}

function validateRecord(
  definition: FormDefinition,
  targets: ContentTargets,
  input: unknown,
  basePath: string,
): ValidationResult<FormData> {
  const parsed = parseWithSchema(formDataSchema, input, 'data.invalid');
  const shapeIssues = [...(parsed.ok ? [] : parsed.issues), ...checkProtoKeyShapes(input)];
  if (!parsed.ok || shapeIssues.length > 0) {
    return {
      ok: false,
      issues: shapeIssues.map((issue) => ({ ...issue, path: basePath + issue.path })),
    };
  }
  const data = parsed.value;
  // zod は __proto__ というキーを結果から除くので、キーの名前（仕様にない項目・一覧）は読み込んだままの値で確かめる。
  // 形は上で確かめたので、印字データの型として読める。返す値は、__proto__ を除いた zod の結果にする。
  const raw = input as FormData;
  const issues = [
    ...checkFields(definition.inputs.values ?? {}, raw.values ?? {}, `${basePath}/values`),
    ...checkLists(definition, raw, basePath),
    ...checkRecordContent(definition, targets, data, basePath),
  ];
  return hasErrors(issues) ? { ok: false, issues } : { ok: true, value: data, issues };
}

function checkLists(definition: FormDefinition, data: FormData, basePath: string): Issue[] {
  const specs = definition.inputs.lists ?? {};
  const lists = data.lists ?? {};
  const unknownLists = Object.keys(lists)
    .filter((name) => ownValue(specs, name) === undefined)
    .map((name) =>
      createWarning(
        'data.unknown_list',
        appendPointer(basePath, 'lists', name),
        `一覧「${name}」は帳票の inputs にありません`,
      ),
    );
  const rowIssues = Object.entries(specs).flatMap(([name, spec]) => {
    const rows = ownValue(lists, name) ?? [];
    return [
      ...checkRowCount(spec.maxRows, rows.length, appendPointer(basePath, 'lists', name)),
      ...rows.flatMap((row: Row, index) =>
        checkFields(spec.fields, row, appendPointer(basePath, 'lists', name, index)),
      ),
    ];
  });
  return [...unknownLists, ...rowIssues];
}

function checkRowCount(maxRows: number | undefined, count: number, path: string): Issue[] {
  if (maxRows === undefined || count <= maxRows) {
    return [];
  }
  return [
    createError('data.too_many_rows', path, `行が多すぎます（${count} 行。上限は ${maxRows} 行）`),
  ];
}

/** 項目を確かめる。項目名は印字データのキーで / や ~ も書けるので、場所は JSON Pointer の規則で書く。 */
function checkFields(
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
  }
}
