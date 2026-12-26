import { validateCatalog, type Catalog } from '@paperloom/core';
import type { FileSource } from '../sources/file-source.js';
import { directoryOf, fileNameOf, joinPath } from '../sources/relative-path.js';
import { classifyJson, isRecord } from './classify-json.js';
import { NO_PART_USAGES, readPartUsages, type PartUsages } from './part-usages.js';

/**
 * 置き場の JSON を読み、帳票定義・印字データ・カタログに分けた索引を作る。
 * 帳票定義ごとに、使えそうな印字データと画像の起点もここで決める。
 */

export interface DefinitionEntry {
  readonly path: string;
  readonly id: string;
  readonly version: number | undefined;
  readonly title: string;
  /** 派生定義（extends あり）か。 */
  readonly isVariant: boolean;
}

/** 共通部品のファイル。 */
export type PartEntry = Pick<DefinitionEntry, 'path' | 'id' | 'version' | 'title'>;

export interface UnreadableFile {
  readonly path: string;
  readonly message: string;
}

export interface FileIndex {
  readonly definitions: readonly DefinitionEntry[];
  readonly parts: readonly PartEntry[];
  /** 共通部品ごとの、使っている帳票定義。 */
  readonly partUsages: PartUsages;
  readonly dataFiles: readonly string[];
  readonly catalogs: readonly { readonly path: string; readonly catalog: Catalog }[];
  readonly unreadable: readonly UnreadableFile[];
}

export interface ReadResult {
  readonly path: string;
  readonly json?: unknown;
  readonly error?: string;
}

/** 置き場のすべての JSON を読んで索引を作る。 */
export async function readFileIndex(source: FileSource): Promise<FileIndex> {
  const results = await Promise.all(
    source.files.map(async (path): Promise<ReadResult> => {
      try {
        return { path, json: await source.readJson(path) };
      } catch (error) {
        return { path, error: error instanceof Error ? error.message : String(error) };
      }
    }),
  );
  const index = buildFileIndex(results);
  if (index.parts.length === 0) return index;
  return { ...index, partUsages: await readPartUsages(index.definitions, results) };
}

/** 読んだ JSON を種類ごとに分ける。共通部品の使用先（partUsages）は、読み込みが要るので readFileIndex が加える。 */
export function buildFileIndex(results: readonly ReadResult[]): FileIndex {
  const definitions: DefinitionEntry[] = [];
  const parts: PartEntry[] = [];
  const dataFiles: string[] = [];
  const catalogs: { path: string; catalog: Catalog }[] = [];
  const unreadable: UnreadableFile[] = [];
  for (const { path, json, error } of results) {
    if (error !== undefined) {
      unreadable.push({ path, message: error });
      continue;
    }
    const kind = classifyJson(json);
    if (kind === 'definition') definitions.push(definitionEntryOf(path, json));
    else if (kind === 'part') parts.push(partEntryOf(path, json));
    else if (kind === 'data') dataFiles.push(path);
    else if (kind === 'catalog') addCatalog(path, json, catalogs, unreadable);
  }
  return { definitions, parts, partUsages: NO_PART_USAGES, dataFiles, catalogs, unreadable };
}

function definitionEntryOf(path: string, json: unknown): DefinitionEntry {
  return { ...partEntryOf(path, json), isVariant: isRecord(json) && 'extends' in json };
}

/** 書きかけで id などがないファイルも、一覧に出せるようにする。 */
function partEntryOf(path: string, json: unknown): PartEntry {
  const value = isRecord(json) ? json : {};
  const id = typeof value['id'] === 'string' ? value['id'] : fileNameOf(path);
  return {
    path,
    id,
    version: typeof value['version'] === 'number' ? value['version'] : undefined,
    title: typeof value['title'] === 'string' ? value['title'] : id,
  };
}

function addCatalog(
  path: string,
  json: unknown,
  catalogs: { path: string; catalog: Catalog }[],
  unreadable: UnreadableFile[],
): void {
  const result = validateCatalog(json);
  if (result.ok) {
    catalogs.push({ path, catalog: result.value });
  } else {
    unreadable.push({ path, message: result.issues.map((issue) => issue.message).join(' / ') });
  }
}

/**
 * 帳票定義に使えそうな印字データ。カタログに書かれたデータを先に、
 * 次にファイル名が帳票定義と同じ名前で始まるデータ（item-label-v2.json なら item-label-*.json）を並べる。
 */
export function dataCandidatesOf(definitionPath: string, index: FileIndex): string[] {
  const fromCatalog = index.catalogs.flatMap(({ path, catalog }) =>
    catalogDatasetsOf(definitionPath, directoryOf(path), catalog),
  );
  const stem = stemOf(definitionPath);
  const byName = index.dataFiles.filter((file) => fileNameOf(file).startsWith(stem));
  return [...new Set([...fromCatalog, ...byName])];
}

function catalogDatasetsOf(definitionPath: string, base: string, catalog: Catalog): string[] {
  return catalog.forms.flatMap((form) => {
    const listsDefinition = form.versions.some(
      (version) => joinPath(base, version.file) === definitionPath,
    );
    if (!listsDefinition) return [];
    return (form.datasets ?? []).flatMap((dataset) => joinPath(base, dataset.file) ?? []);
  });
}

/** ファイル名から版（-v2）と拡張子を除いた部分。 */
function stemOf(path: string): string {
  return fileNameOf(path)
    .replace(/\.json$/, '')
    .replace(/-v\d+$/, '');
}

/**
 * 画像の相対パスの起点になるフォルダ。帳票定義から上にたどって最初に catalog.json があるフォルダ、
 * なければ帳票定義のフォルダ。作例アプリと描画確認のコマンド（render-check）と同じ決め方にする。
 * ただし、たどるのは置き場（開いたフォルダ）の中だけ。開発サーバは置き場の外のファイルを返さないので、
 * 置き場の外の catalog.json を起点にしても画像を読めないため（README の「注意」）。
 */
export function assetBaseOf(definitionPath: string, index: FileIndex): string {
  const catalogFolders = index.catalogs.map(({ path }) => directoryOf(path));
  for (let folder = directoryOf(definitionPath); ; folder = directoryOf(folder)) {
    if (catalogFolders.includes(folder)) return folder;
    if (folder === '') return directoryOf(definitionPath);
  }
}
