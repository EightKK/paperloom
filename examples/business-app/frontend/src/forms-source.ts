import {
  resolveDefinition,
  validateCatalog,
  validateDefinition,
  validateRecords,
  type Catalog,
  type FormData,
  type FormDefinition,
  type Issue,
} from '@paperloom/core';
import type { Selection } from './form-selection.js';

/**
 * 帳票の置き場（/forms/）から、帳票の一覧・帳票定義・見本の印字データを読み込む。
 * 帳票の置き場は examples/business-app/forms の1か所で、サーバ（Spring Boot）も同じファイルで PDF を作る。
 * 実際の業務では、置き場を S3 などにして、デプロイなしで帳票定義を差し替える。
 * どの帳票・版・データを読むか（URL の指定の読み取り）は form-selection.ts で決める。
 */

export const FORMS_BASE_URL = new URL('forms/', document.baseURI);

/** 帳票定義の中の画像（images/…）を、帳票の置き場からの URL にする。 */
export function resolveFormAsset(path: string): string {
  return new URL(path, FORMS_BASE_URL).href;
}

/** 帳票定義の中の画像の相対パスを、base からのURLにする関数を作る。 */
export function assetResolverFor(base: URL): (path: string) => string {
  return (path) => new URL(path, base).href;
}

async function fetchJson(url: URL): Promise<unknown> {
  const response = await fetch(url, { cache: 'no-store' });
  if (!response.ok) {
    throw new Error(`${url.pathname} を読み込めませんでした（HTTP ${response.status}）`);
  }
  return response.json();
}

export async function loadCatalog(): Promise<Catalog> {
  const result = validateCatalog(await fetchJson(new URL('catalog.json', FORMS_BASE_URL)));
  if (!result.ok) {
    throw new Error(
      `catalog.json に誤りがあります：${result.issues.map((issue) => issue.message).join(' / ')}`,
    );
  }
  return result.value;
}

export interface LoadedForm {
  readonly definition: FormDefinition | undefined;
  readonly records: readonly FormData[];
  readonly definitionIssues: readonly Issue[];
  readonly dataIssues: readonly Issue[];
}

/** 選んだ版の帳票定義と印字データを読み込み、検証する。 */
export async function loadForm(selection: Selection): Promise<LoadedForm> {
  const versionEntry = selection.form.versions.find((entry) => entry.version === selection.version);
  if (versionEntry === undefined) {
    throw new Error(`版 ${selection.version} がカタログにありません`);
  }
  const dataset = selection.form.datasets?.find((entry) => entry.id === selection.datasetId);
  return loadFiles(
    new URL(versionEntry.file, FORMS_BASE_URL),
    dataset === undefined ? undefined : new URL(dataset.file, FORMS_BASE_URL),
  );
}

/**
 * 帳票定義と印字データのファイルを読み込み、検証する。印字データがなければ空のデータで描く。
 * 派生定義（extends あり）なら、基の定義を派生定義のURLからの相対パスで読み込んで重ねる。
 */
export async function loadFiles(definitionUrl: URL, dataUrl: URL | undefined): Promise<LoadedForm> {
  const definition = await resolveDefinition(await fetchJson(definitionUrl), (reference) =>
    fetchJson(new URL(reference, definitionUrl)),
  );
  if (!definition.ok) {
    return {
      definition: undefined,
      records: [],
      definitionIssues: definition.issues,
      dataIssues: [],
    };
  }
  if (dataUrl === undefined) {
    return {
      definition: definition.value,
      records: [{}],
      definitionIssues: definition.issues,
      dataIssues: [],
    };
  }
  const data = validateRecords(definition.value, await fetchJson(dataUrl));
  return {
    definition: data.ok ? definition.value : undefined,
    records: data.ok ? data.value : [],
    definitionIssues: definition.issues,
    dataIssues: data.issues,
  };
}

const definitionCache = new Map<string, Promise<FormDefinition>>();

/**
 * 帳票の置き場の帳票定義を読み、検証して返す（同じファイルは一度だけ読む）。
 * サーバが「この帳票定義で描く」と返したファイル（definitionFile）を読むときに使う。
 */
export function loadDefinitionFile(file: string): Promise<FormDefinition> {
  const url = new URL(file, FORMS_BASE_URL);
  let cached = definitionCache.get(url.href);
  if (cached === undefined) {
    cached = (async () => {
      const result = await resolveDefinition(await fetchJson(url), (reference) =>
        fetchJson(new URL(reference, url)),
      );
      if (!result.ok) {
        throw new Error(
          `${file} に誤りがあります：${result.issues.map((issue) => issue.message).join(' / ')}`,
        );
      }
      return result.value;
    })();
    cached.catch(() => definitionCache.delete(url.href));
    definitionCache.set(url.href, cached);
  }
  return cached;
}

/** 帳票定義（JSON）を検証する。サーバが帳票定義そのものを返すとき（得意先ラベル）に使う。 */
export function checkDefinitionJson(json: unknown): FormDefinition {
  const result = validateDefinition(json);
  if (!result.ok) {
    throw new Error(
      `帳票定義に誤りがあります：${result.issues.map((issue) => issue.message).join(' / ')}`,
    );
  }
  return result.value;
}

export interface CheckedRecords {
  readonly records: readonly FormData[];
  readonly issues: readonly Issue[];
}

/**
 * サーバから受け取った印字データを、帳票定義の inputs で確かめる。
 * 誤りがあっても描画は止めない（現場の表示を止めない）。問題は画面の端に出す。
 */
export function checkRecords(
  definition: FormDefinition,
  records: readonly FormData[],
): CheckedRecords {
  const result = validateRecords(definition, records);
  return { records: result.ok ? result.value : records, issues: result.issues };
}
