import type { Catalog, CatalogForm } from '@paperloom/core';
import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  directFilesFromUrl,
  selectionFromUrl,
  selectionOf,
  selectionToUrl,
} from '../src/form-selection.js';

/** 帳票の見本の画面で開く帳票を、URL の指定とカタログから決める。 */

const ITEM_LABEL = {
  id: 'itemLabel',
  title: '現品票',
  publishedVersion: 2,
  versions: [
    { version: 1, file: 'definitions/item-label-v1.json' },
    { version: 2, file: 'definitions/item-label-v2.json' },
    { version: 3, file: 'definitions/item-label-v3.json' },
  ],
  datasets: [
    { id: 'batch', name: 'まとめて', file: 'data/item-label-batch.json' },
    { id: 'longText', name: '長い文字', file: 'data/item-label-long.json' },
  ],
} as CatalogForm;
const ENVELOPE = {
  id: 'envelope',
  title: '封筒',
  publishedVersion: 1,
  versions: [{ version: 1, file: 'definitions/envelope-v1.json' }],
} as CatalogForm;
const CATALOG = { forms: [ITEM_LABEL, ENVELOPE] } as unknown as Catalog;

describe('selectionOf', () => {
  it('版とデータを指定しなければ、公開版と最初のデータを選ぶ', () => {
    expect(selectionOf(ITEM_LABEL)).toEqual({ form: ITEM_LABEL, version: 2, datasetId: 'batch' });
  });

  it('カタログにある版とデータなら、指定どおりに選ぶ', () => {
    expect(selectionOf(ITEM_LABEL, 3, 'longText')).toEqual({
      form: ITEM_LABEL,
      version: 3,
      datasetId: 'longText',
    });
  });

  it('カタログにない版とデータは、公開版と最初のデータにする', () => {
    expect(selectionOf(ITEM_LABEL, 9, 'missing')).toEqual({
      form: ITEM_LABEL,
      version: 2,
      datasetId: 'batch',
    });
  });

  it('試し刷りのデータがない帳票は、データを選ばない', () => {
    expect(selectionOf(ENVELOPE).datasetId).toBeUndefined();
  });
});

describe('selectionFromUrl と selectionToUrl', () => {
  it('URL の指定から選び、選んだものを URL の指定に戻す', () => {
    const selection = selectionFromUrl(
      CATALOG,
      new URLSearchParams('form=itemLabel&version=1&dataset=longText'),
    );
    expect(selection).toEqual({ form: ITEM_LABEL, version: 1, datasetId: 'longText' });
    expect(selectionToUrl(selection)).toBe('?form=itemLabel&version=1&dataset=longText');
  });

  it('帳票の指定がないかカタログにないときは、最初の帳票を選ぶ', () => {
    expect(selectionFromUrl(CATALOG, new URLSearchParams('form=missing')).form).toBe(ITEM_LABEL);
    expect(selectionFromUrl(CATALOG, new URLSearchParams('version=abc')).version).toBe(2);
  });

  it('データを選んでいなければ、URL に dataset を書かない', () => {
    expect(selectionToUrl({ form: ENVELOPE, version: 1, datasetId: undefined })).toBe(
      '?form=envelope&version=1',
    );
  });

  it('帳票のないカタログは誤り', () => {
    const empty = { forms: [] } as unknown as Catalog;
    expect(() => selectionFromUrl(empty, new URLSearchParams())).toThrow('帳票がありません');
  });
});

describe('directFilesFromUrl', () => {
  // 画面の外（node）で動かすので、画面の URL を決めておく。
  const PAGE_URL = 'http://localhost:5173/app/';

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function stubPage(): void {
    vi.stubGlobal('document', { baseURI: PAGE_URL });
    vi.stubGlobal('location', new URL(PAGE_URL));
  }

  it('definition がなければ、カタログから選ぶ（undefined）', () => {
    stubPage();
    expect(directFilesFromUrl(new URLSearchParams('data=a.json'))).toBeUndefined();
  });

  it('画像の置き場を指定しなければ、帳票定義と同じ場所にする', () => {
    stubPage();
    const files = directFilesFromUrl(
      new URLSearchParams('definition=/files/forms/a.json&data=/files/data/a.json'),
    );
    expect(files?.definition.href).toBe('http://localhost:5173/files/forms/a.json');
    expect(files?.data?.href).toBe('http://localhost:5173/files/data/a.json');
    expect(files?.assetBase.href).toBe('http://localhost:5173/files/forms/');
  });

  it('ほかのオリジンのファイルは開かない', () => {
    stubPage();
    expect(
      directFilesFromUrl(new URLSearchParams('definition=https://example.com/a.json')),
    ).toBeUndefined();
    const files = directFilesFromUrl(
      new URLSearchParams('definition=a.json&data=https://example.com/b.json'),
    );
    expect(files?.definition.href).toBe('http://localhost:5173/app/a.json');
    expect(files?.data).toBeUndefined();
  });
});
