import { readFile } from 'node:fs/promises';
import { dirname, resolve } from 'node:path';
import { formDataSchema, type FormData } from '../definition/form-data.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { errorReasonOf, isJsonObject } from '../definition/unknown-value.js';
import { resolveDefinition, type DefinitionLoader } from '../validation/resolve-definition.js';
import { createError, type Issue, type ValidationResult } from '../validation/issue.js';
import { parseWithSchema } from '../validation/schema-issues.js';

export type JsonRead =
  { readonly ok: true; readonly value: unknown } | { readonly ok: false; readonly issue: Issue };

/** JSON ファイルを読む。読めないときは、検証結果の形で理由を返す。 */
export async function readJson(file: string): Promise<JsonRead> {
  try {
    const text = await readFile(file, 'utf8');
    // Windows のメモ帳などが付ける BOM を取り除く。
    return { ok: true, value: JSON.parse(text.replace(/^﻿/, '')) };
  } catch (error) {
    return {
      ok: false,
      issue: createError('schema.invalid', '', `JSONとして読めません：${errorReasonOf(error)}`),
    };
  }
}

/**
 * 帳票定義のファイルを読み、検証した結果。isReadable が false なら、ファイルを JSON として読めず、
 * その理由が issues に1件だけ入る（検証はしていない）。
 */
export type DefinitionFileLoad = ValidationResult<FormDefinition> & {
  readonly isReadable: boolean;
};

/**
 * 帳票定義のファイルを読んで検証する。派生定義なら、基の帳票定義をこのファイルからの相対パスで読み込み、
 * 重ねてから検証する（resolveDefinition）。コマンドが帳票定義を読むときは、すべてこの関数を通す。
 *
 * @example
 * const definition = await loadDefinitionFile('forms/delivery-note-v2.json');
 * if (!definition.ok) console.error(definition.issues);
 */
export async function loadDefinitionFile(file: string): Promise<DefinitionFileLoad> {
  const input = await readJson(file);
  if (!input.ok) {
    return { ok: false, issues: [input.issue], isReadable: false };
  }
  const definition = await resolveDefinition(input.value, fileDefinitionLoader(file));
  return { ...definition, isReadable: true };
}

export type FormDataRead =
  | { readonly ok: true; readonly value: FormData }
  | { readonly ok: false; readonly message: string };

/**
 * 印字データのファイル（sample-data の基の印字データ）を読む。配列なら最初の1件を使う。
 * 読めない・印字データの形（formDataSchema）でないときは、黙って無視せずに理由を返す（指定したファイルの
 * 書き誤りに気づかないまま、バーコードの項目が空のデータを作らないため）。
 *
 * @example await readFormDataFile('data.json') // { ok: true, value: { values: { … } } }
 */
export async function readFormDataFile(file: string): Promise<FormDataRead> {
  const input = await readJson(file);
  if (!input.ok) {
    return { ok: false, message: `${file} を読めません。${input.issue.message}` };
  }
  const value: unknown = Array.isArray(input.value) ? input.value[0] : input.value;
  if (!isJsonObject(value)) {
    return {
      ok: false,
      message: `${file} は印字データ（{ "values": … } のオブジェクト）か、その配列にしてください`,
    };
  }
  // 作った後のデータの検証（validateRecords）では、基の印字データの形の誤りは分からないので、ここで確かめる。
  const data = parseWithSchema(formDataSchema, value, 'data.invalid');
  if (!data.ok) {
    const basePath = Array.isArray(input.value) ? '/0' : '';
    const reasons = data.issues.map((issue) => `${basePath}${issue.path || '/'} ${issue.message}`);
    return { ok: false, message: `${file} は印字データの形ではありません。${reasons.join('、')}` };
  }
  return { ok: true, value: data.value };
}

/**
 * 派生定義の基の帳票定義を、派生定義のファイルからの相対パスで読み込む関数を作る。
 *
 * @param definitionFile 派生定義のファイル
 */
function fileDefinitionLoader(definitionFile: string): DefinitionLoader {
  return async (reference) => {
    const read = await readJson(resolve(dirname(definitionFile), reference));
    if (!read.ok) {
      throw new Error(read.issue.message);
    }
    return read.value;
  };
}
