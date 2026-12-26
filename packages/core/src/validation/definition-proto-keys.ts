import { z } from 'zod';
import { identifierSchema } from '../definition/primitives.js';
import { isJsonObject } from '../definition/unknown-value.js';
import { ownValue } from '../values/own-value.js';
import { appendPointer, type Issue } from './issue.js';
import { PROTO_KEY } from './proto-keys.js';
import { parseWithSchema, type SchemaParseResult } from './schema-issues.js';

/**
 * 帳票定義のキー __proto__。zod の record は、このキーを確かめずに結果から落とす（proto-keys.ts を参照）。そのままでは、
 * 書いた文言や書式がないものとして扱われても気づけず、名前の誤りとして知らせる Java の検証とも結果が違う。
 * そこで、名前を自由に書ける所の __proto__ をここで確かめる。項目の決まっている所の __proto__ は、
 * zod が仕様にない項目として知らせる。
 */

/** 確かめる値と、その場所（JSON Pointer）。 */
interface Located {
  readonly value: unknown;
  readonly path: string;
}

/**
 * 帳票定義か派生定義の形を確かめる。入れ子の深さ（findTooDeepNesting）は先に確かめておく。
 *
 * @example parseDefinition(formDefinitionSchema, JSON.parse('{ "texts": { "__proto__": "x" }, … }')) // /texts/__proto__ の schema.invalid
 */
export function parseDefinition<T>(schema: z.ZodType<T>, input: unknown): SchemaParseResult<T> {
  const parsed = parseWithSchema(schema, input, 'schema.invalid');
  const protoIssues = [
    ...nameDictionariesOf(input).flatMap(checkName),
    ...recordsOf({ value: input, path: '' }, 'part', 'fields').flatMap(checkName),
    ...recordsOf({ value: input, path: '' }, 'map', 'entries').flatMap(checkEntryValue),
  ];
  if (protoIssues.length === 0) {
    return parsed;
  }
  return { ok: false, issues: [...(parsed.ok ? [] : parsed.issues), ...protoIssues] };
}

/** 英字で始まる名前をキーに書く所（文言・書式・共通部品の項目・部品の上書き・印字データの項目と一覧・一覧の行の項目）。 */
function nameDictionariesOf(input: unknown): Located[] {
  const inputs = childOf({ value: input, path: '' }, 'inputs');
  const lists = childOf(inputs, 'lists');
  const listSpecs = isJsonObject(lists.value) ? Object.keys(lists.value) : [];
  return [
    childOf({ value: input, path: '' }, 'texts'),
    childOf({ value: input, path: '' }, 'formats'),
    childOf({ value: input, path: '' }, 'fields'),
    childOf({ value: input, path: '' }, 'overrides'),
    childOf(inputs, 'values'),
    lists,
    ...listSpecs.map((name) => childOf(childOf(lists, name), 'fields')),
  ];
}

/** 帳票定義の中のすべての、type が指定のもの（書式 map・共通部品を使う場所 part）の、key の対応表。 */
function recordsOf(parent: Located, type: string, key: string): Located[] {
  const { value } = parent;
  if (typeof value !== 'object' || value === null) {
    return [];
  }
  const own = isJsonObject(value) && ownValue(value, 'type') === type ? [childOf(parent, key)] : [];
  const children = Object.entries(value).flatMap(([name, child]) =>
    recordsOf({ value: child, path: appendPointer(parent.path, name) }, type, key),
  );
  return [...own, ...children];
}

function childOf({ value, path }: Located, key: string): Located {
  return {
    value: isJsonObject(value) ? ownValue(value, key) : undefined,
    path: appendPointer(path, key),
  };
}

/** 名前としての __proto__ の誤り。中の値は、使えない名前の下なので確かめない（zod のほかの名前の扱いと同じ）。 */
function checkName(dictionary: Located): Issue[] {
  return hasProtoKey(dictionary) ? checkAt(dictionary, identifierSchema, PROTO_KEY) : [];
}

/** 対応表の __proto__ の値の誤り。対応表のキーは印字データの値なので、名前としては確かめない。 */
function checkEntryValue(entries: Located): Issue[] {
  return hasProtoKey(entries)
    ? checkAt(entries, z.string(), childOf(entries, PROTO_KEY).value)
    : [];
}

function hasProtoKey({ value }: Located): boolean {
  return isJsonObject(value) && Object.hasOwn(value, PROTO_KEY);
}

function checkAt(parent: Located, schema: z.ZodType, value: unknown): Issue[] {
  const result = parseWithSchema(schema, value, 'schema.invalid');
  return result.ok
    ? []
    : result.issues.map((issue) => ({ ...issue, path: appendPointer(parent.path, PROTO_KEY) }));
}
