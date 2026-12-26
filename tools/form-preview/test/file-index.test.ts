import { describe, expect, it } from 'vitest';
import { classifyJson } from '../src/forms/classify-json.js';
import {
  dataOptionsOf,
  defaultDataKeyOf,
  findDataOption,
  optgroupsOf,
} from '../src/forms/data-options.js';
import { assetBaseOf, buildFileIndex, dataCandidatesOf } from '../src/forms/file-index.js';
import { directoryOf, fileNameOf, joinPath } from '../src/sources/relative-path.js';

const definition = (id: string, extra: object = {}) => ({
  formatVersion: 1,
  id,
  version: 1,
  title: `${id} の帳票`,
  body: { type: 'box', children: [] },
  ...extra,
});

const catalog = {
  forms: [
    {
      id: 'itemLabel',
      title: '現品票',
      publishedVersion: 2,
      versions: [{ version: 2, file: 'definitions/item-label-v2.json' }],
      datasets: [{ id: 'batch', name: 'まとめて', file: 'data/batch.json' }],
    },
  ],
};

const index = buildFileIndex([
  { path: 'forms/catalog.json', json: catalog },
  { path: 'forms/definitions/item-label-v2.json', json: definition('itemLabel') },
  { path: 'forms/definitions/waybill-v1.json', json: definition('waybill') },
  { path: 'forms/data/batch.json', json: [{ values: { a: 1 } }] },
  { path: 'forms/data/item-label-long.json', json: { values: { a: 1 } } },
  { path: 'forms/data/other.json', json: { lists: {} } },
  { path: 'forms/broken.json', error: 'JSON として読めません' },
  { path: 'labels/variant-v1.json', json: { formatVersion: 1, id: 'v', extends: './base.json' } },
  { path: 'package.json', json: { name: 'x' } },
]);

describe('classifyJson', () => {
  it('中身の形から、帳票定義・カタログ・印字データを見分ける', () => {
    expect(classifyJson(definition('a'))).toBe('definition');
    expect(classifyJson({ formatVersion: 1, extends: './a.json' })).toBe('definition');
    expect(classifyJson(catalog)).toBe('catalog');
    expect(classifyJson({ values: {} })).toBe('data');
    expect(classifyJson([{ values: {} }, { lists: {} }])).toBe('data');
    expect(classifyJson({ $schema: '../x.json', values: {} })).toBe('data');
  });

  it('どれでもないものは other', () => {
    expect(classifyJson({ name: 'x' })).toBe('other');
    expect(classifyJson([])).toBe('other');
    expect(classifyJson([1, 2])).toBe('other');
    expect(classifyJson('text')).toBe('other');
    expect(classifyJson(null)).toBe('other');
  });
});

describe('buildFileIndex', () => {
  it('帳票定義・印字データ・カタログ・読めないファイルに分ける', () => {
    expect(index.definitions.map((entry) => entry.path)).toEqual([
      'forms/definitions/item-label-v2.json',
      'forms/definitions/waybill-v1.json',
      'labels/variant-v1.json',
    ]);
    expect(index.definitions[0]).toMatchObject({ id: 'itemLabel', version: 1, isVariant: false });
    expect(index.definitions[2]?.isVariant).toBe(true);
    expect(index.dataFiles).toHaveLength(3);
    expect(index.catalogs).toHaveLength(1);
    expect(index.unreadable).toEqual([
      { path: 'forms/broken.json', message: 'JSON として読めません' },
    ]);
  });

  it('カタログの形が誤っていれば、読めないファイルとして知らせる', () => {
    const result = buildFileIndex([{ path: 'catalog.json', json: { forms: [{ id: 1 }] } }]);
    expect(result.catalogs).toEqual([]);
    expect(result.unreadable[0]?.path).toBe('catalog.json');
  });
});

describe('dataCandidatesOf', () => {
  it('カタログのデータを先に、ファイル名が同じ名前で始まるデータを後に並べる', () => {
    expect(dataCandidatesOf('forms/definitions/item-label-v2.json', index)).toEqual([
      'forms/data/batch.json',
      'forms/data/item-label-long.json',
    ]);
  });

  it('見つからなければ空', () => {
    expect(dataCandidatesOf('forms/definitions/waybill-v1.json', index)).toEqual([]);
  });
});

describe('assetBaseOf', () => {
  it('上にたどって最初に catalog.json があるフォルダを画像の起点にする', () => {
    expect(assetBaseOf('forms/definitions/item-label-v2.json', index)).toBe('forms');
  });

  it('catalog.json がなければ帳票定義のフォルダ', () => {
    expect(assetBaseOf('labels/variant-v1.json', index)).toBe('labels');
  });
});

describe('dataOptionsOf', () => {
  it('候補・見本・ほかのデータに分け、候補があれば最初の候補を選ぶ', () => {
    const groups = dataOptionsOf(['forms/data/batch.json'], index.dataFiles);
    expect(groups.candidates.map((option) => option.key)).toEqual(['file:forms/data/batch.json']);
    expect(groups.others).toHaveLength(2);
    expect(defaultDataKeyOf(groups)).toBe('file:forms/data/batch.json');
  });

  it('候補がなければ見本を選ぶ', () => {
    expect(defaultDataKeyOf(dataOptionsOf([], index.dataFiles))).toBe('sample:label');
  });

  it('自動で作った試験データを、説明の付いた選択肢にする', () => {
    const cases = [{ id: 'rows-0', description: '一覧が 0 行' }];
    const groups = dataOptionsOf([], [], cases);
    expect(groups.cases).toEqual([
      { key: 'case:rows-0', label: '一覧が 0 行', choice: { kind: 'case', id: 'rows-0' } },
    ]);
    expect(findDataOption(groups, 'case:rows-0')).toBe(groups.cases[0]);
    expect(optgroupsOf(groups).at(-1)?.label).toBe('自動で作った試験データ');
  });

  it('選択肢の欄は候補・見本・ほかのデータの順に並べ、選択肢のない欄は出さない', () => {
    const labelsOf = (candidates: readonly string[], dataFiles: readonly string[]) =>
      optgroupsOf(dataOptionsOf(candidates, dataFiles)).map((optgroup) => optgroup.label);
    expect(labelsOf(['forms/data/batch.json'], index.dataFiles)).toEqual([
      'この帳票のデータ',
      '見本（inputs から作る）',
      'ほかのデータ',
    ]);
    expect(labelsOf([], [])).toEqual(['見本（inputs から作る）']);
  });
});

describe('relative-path', () => {
  it('フォルダからの相対パスをたどる', () => {
    expect(joinPath('forms/definitions', '../images/logo.png')).toBe('forms/images/logo.png');
    expect(joinPath('forms', './images/a.svg')).toBe('forms/images/a.svg');
    expect(joinPath('', 'a.json')).toBe('a.json');
  });

  it('置き場の外・URL・絶対パスは undefined', () => {
    expect(joinPath('forms', '../../a.json')).toBeUndefined();
    expect(joinPath('forms', 'https://example.com/a.png')).toBeUndefined();
    expect(joinPath('forms', '/a.png')).toBeUndefined();
  });

  it('フォルダとファイル名に分ける', () => {
    expect(directoryOf('a/b/c.json')).toBe('a/b');
    expect(directoryOf('c.json')).toBe('');
    expect(fileNameOf('a/b/c.json')).toBe('c.json');
  });
});
