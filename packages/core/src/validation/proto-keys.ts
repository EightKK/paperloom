import type { z } from 'zod';
import { listRowsSchema, scalarValueSchema } from '../definition/form-data.js';
import { ownValue } from '../values/own-value.js';
import { appendPointer, type Issue } from './issue.js';
import { parseWithSchema } from './schema-issues.js';

/**
 * 印字データのキー __proto__。JSON.parse は自分のキーとして読むが、zod の record はこのキーを結果に写さず
 * （結果のオブジェクトの prototype を書き換えないため）、値の形も確かめない。Java の検証は他のキーと同じに扱うので、
 * 同じ結果になるよう、values・lists・一覧の行の __proto__ の値の形をここで確かめる。
 * 名前の検証（仕様にない項目・一覧）は、validate-data.ts が読み込んだままの値のキーで行う。
 */
const PROTO_KEY = '__proto__';

type UnknownRecord = Readonly<Record<string, unknown>>;

/**
 * 1件の印字データの __proto__ の値のうち、形に合わないもの（data.invalid）。
 * 場所は、1件の印字データの中の JSON Pointer。
 */
export function checkProtoKeyShapes(input: unknown): Issue[] {
  if (!isRecord(input)) {
    return [];
  }
  const values = ownValue(input, 'values');
  const lists = ownValue(input, 'lists');
  return [
    ...checkProtoValue(values, scalarValueSchema, '/values'),
    ...checkProtoValue(lists, listRowsSchema, '/lists'),
    ...rowsOf(lists).flatMap(({ row, path }) => checkProtoValue(row, scalarValueSchema, path)),
  ];
}

function checkProtoValue(record: unknown, schema: z.ZodType, path: string): Issue[] {
  if (!isRecord(record) || !Object.hasOwn(record, PROTO_KEY)) {
    return [];
  }
  const result = parseWithSchema(schema, ownValue(record, PROTO_KEY), 'data.invalid');
  const keyPath = appendPointer(path, PROTO_KEY);
  return result.ok ? [] : result.issues.map((issue) => ({ ...issue, path: keyPath + issue.path }));
}

/** すべての一覧（名前が __proto__ のものも含む）の行と、その場所。 */
function rowsOf(lists: unknown): { readonly row: unknown; readonly path: string }[] {
  if (!isRecord(lists)) {
    return [];
  }
  return Object.entries(lists).flatMap(([name, rows]) =>
    Array.isArray(rows)
      ? rows.map((row: unknown, index) => ({ row, path: appendPointer('/lists', name, index) }))
      : [],
  );
}

function isRecord(value: unknown): value is UnknownRecord {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}
