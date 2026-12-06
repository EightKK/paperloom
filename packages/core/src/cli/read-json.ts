import { readFile } from 'node:fs/promises';
import { dirname, resolve } from 'node:path';
import type { FormData } from '../definition/form-data.js';
import type { DefinitionLoader } from '../validation/resolve-definition.js';
import type { Issue } from '../validation/issue.js';

export type JsonRead =
  { readonly ok: true; readonly value: unknown } | { readonly ok: false; readonly issue: Issue };

/** JSON ファイルを読む。読めないときは、検証結果の形で理由を返す。 */
export async function readJson(file: string): Promise<JsonRead> {
  try {
    const text = await readFile(file, 'utf8');
    // Windows のメモ帳などが付ける BOM を取り除く。
    return { ok: true, value: JSON.parse(text.replace(/^﻿/, '')) };
  } catch (error) {
    const reason = error instanceof Error ? error.message : String(error);
    return {
      ok: false,
      issue: {
        severity: 'error',
        code: 'schema.invalid',
        path: '',
        message: `JSONとして読めません：${reason}`,
      },
    };
  }
}

export type FormDataRead =
  | { readonly ok: true; readonly value: FormData }
  | { readonly ok: false; readonly message: string };

/**
 * 印字データのファイル（sample-data の基の印字データ）を読む。配列なら最初の1件を使う。
 * 読めない・印字データの形（オブジェクト）でないときは、黙って無視せずに理由を返す（指定したファイルの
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
  if (typeof value !== 'object' || value === null || Array.isArray(value)) {
    return {
      ok: false,
      message: `${file} は印字データ（{ "values": … } のオブジェクト）か、その配列にしてください`,
    };
  }
  // 中身は、作った試験用の印字データと一緒に validateRecords で確かめる。
  return { ok: true, value: value as FormData };
}

/**
 * 派生定義の基の帳票定義を、派生定義のファイルからの相対パスで読み込む関数を作る。
 *
 * @param definitionFile 派生定義のファイル
 */
export function fileDefinitionLoader(definitionFile: string): DefinitionLoader {
  return async (reference) => {
    const read = await readJson(resolve(dirname(definitionFile), reference));
    if (!read.ok) {
      throw new Error(read.issue.message);
    }
    return read.value;
  };
}
