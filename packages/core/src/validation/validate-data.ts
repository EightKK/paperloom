import { formDataSchema, type FormData, type Row } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import {
  appendPointer,
  createError,
  createWarning,
  hasErrors,
  type Issue,
  type ValidationResult,
} from './issue.js';
import { checkFields } from './field-checks.js';
import { checkProtoKeyShapes } from './proto-keys.js';
import { parseWithSchema } from './schema-issues.js';
import { contentTargetsOf, type ContentTargets } from './content-targets.js';
import { checkRecordContent } from './record-content.js';
import { ownValue } from '../values/own-value.js';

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
