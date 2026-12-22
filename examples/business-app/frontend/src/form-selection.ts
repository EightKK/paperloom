import { findPublishedVersion, type Catalog, type CatalogForm } from '@paperloom/core';

/**
 * 帳票の見本の画面で開く帳票を、URL の指定から決める。カタログの帳票・版・印字データを選ぶか
 * （?form=&version=&dataset=）、ファイルを直接指定する（?definition=&data=&assets=）。
 * ファイルの読み込みは forms-source.ts が行い、ここは画面に依存しない決め方だけを持つ。
 */

/** カタログで選んだ帳票と版と印字データ。 */
export interface Selection {
  readonly form: CatalogForm;
  readonly version: number;
  readonly datasetId: string | undefined;
}

/**
 * カタログを通さずに、ファイルを直接指定して開くときの指定（?definition=&data=&assets=）。
 * 描画確認のコマンド（scripts/check/render-check.mjs）が使う。同じオリジンのファイルだけを開く。
 */
export interface DirectFiles {
  readonly definition: URL;
  readonly data: URL | undefined;
  readonly assetBase: URL;
}

/**
 * URL の指定から、直接開くファイルを読み取る。definition がなければ undefined（カタログから選ぶ）。
 *
 * @example directFilesFromUrl(new URLSearchParams('definition=/tmp/a.json')) // assetBase は /tmp/
 */
export function directFilesFromUrl(params: URLSearchParams): DirectFiles | undefined {
  const definition = sameOriginUrl(params.get('definition'));
  if (definition === undefined) {
    return undefined;
  }
  return {
    definition,
    data: sameOriginUrl(params.get('data')),
    assetBase: sameOriginUrl(params.get('assets')) ?? new URL('./', definition),
  };
}

function sameOriginUrl(value: string | null): URL | undefined {
  if (value === null || value === '') return undefined;
  const url = new URL(value, document.baseURI);
  return url.origin === location.origin ? url : undefined;
}

/**
 * URL の指定（?form=&version=&dataset=）を、カタログに合う選択にする。
 *
 * @example selectionFromUrl(catalog, new URLSearchParams('form=itemLabel')) // 現品票の公開版と最初のデータ
 */
export function selectionFromUrl(catalog: Catalog, params: URLSearchParams): Selection {
  const form = catalog.forms.find((entry) => entry.id === params.get('form')) ?? catalog.forms[0];
  if (form === undefined) {
    throw new Error('catalog.json に帳票がありません');
  }
  return selectionOf(
    form,
    Number(params.get('version')) || undefined,
    params.get('dataset') ?? undefined,
  );
}

/**
 * 帳票と、指定があれば版・印字データを選ぶ。指定がないか見つからなければ、公開版と最初のデータにする。
 *
 * @example selectionOf(form, 2, 'batch') // 第2版と batch のデータ（どちらもあれば）
 */
export function selectionOf(form: CatalogForm, version?: number, datasetId?: string): Selection {
  const hasVersion = form.versions.some((entry) => entry.version === version);
  const hasDataset = form.datasets?.some((entry) => entry.id === datasetId) ?? false;
  return {
    form,
    version: hasVersion && version !== undefined ? version : defaultVersionOf(form),
    datasetId: hasDataset ? datasetId : form.datasets?.[0]?.id,
  };
}

function defaultVersionOf(form: CatalogForm): number {
  const entry = findPublishedVersion(form) ?? form.versions[0];
  if (entry === undefined) {
    throw new Error(`帳票「${form.id}」に版がありません`);
  }
  return entry.version;
}

/**
 * 選択を URL の指定にする。画面を開き直したときに同じ帳票を選べるように、アドレス欄に書く。
 *
 * @example selectionToUrl(selection) // '?form=itemLabel&version=2&dataset=batch'
 */
export function selectionToUrl(selection: Selection): string {
  const params = new URLSearchParams({
    form: selection.form.id,
    version: String(selection.version),
  });
  if (selection.datasetId !== undefined) params.set('dataset', selection.datasetId);
  return `?${params.toString()}`;
}
