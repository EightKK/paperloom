import { describe, expect, it } from 'vitest';
import { findPartAt, listPartUsages, type ResolvedPart } from '../src/index.js';

const partOf = (id: string, partId: string, version: number, path: string): ResolvedPart => ({
  ...{ id, partId, version, title: partId, path },
  file: `parts/${partId}-v${version}.json`,
});

const header = partOf('head', 'header', 1, '/body/children/0');
const address: ResolvedPart = {
  ...partOf('head_to', 'address', 1, '/body/children/0/children/1'),
  parentId: 'head',
};

describe('listPartUsages', () => {
  it('共通部品のファイルごとに、使っている帳票と場所をまとめ、id と版の順に並べる', () => {
    const usages = listPartUsages([
      { form: 'A', file: 'forms/a.json', parts: [header, address] },
      { form: 'なし', file: 'forms/none.json', parts: [] },
      {
        form: 'B',
        file: './forms/b.json',
        parts: [
          partOf('from', 'address', 2, '/body/children/0'),
          partOf('to', 'address', 1, '/body/children/1'),
          partOf('bill', 'address', 1, '/body/children/2'),
        ],
      },
    ]);
    expect(usages.map(({ file, forms }) => [file, forms])).toEqual([
      [
        'forms/parts/address-v1.json',
        [
          {
            form: 'A',
            places: [{ id: 'head_to', path: '/body/children/0/children/1', parentId: 'head' }],
          },
          {
            form: 'B',
            places: [
              { id: 'to', path: '/body/children/1' },
              { id: 'bill', path: '/body/children/2' },
            ],
          },
        ],
      ],
      [
        'forms/parts/address-v2.json',
        [{ form: 'B', places: [{ id: 'from', path: '/body/children/0' }] }],
      ],
      [
        'forms/parts/header-v1.json',
        [{ form: 'A', places: [{ id: 'head', path: '/body/children/0' }] }],
      ],
    ]);
  });
});

describe('findPartAt', () => {
  it.each([
    ['いちばん外側の部品', '/body/children/0', 'head'],
    ['共通部品の中の部品', '/body/children/0/children/0', 'head'],
    ['中の共通部品の部品', '/body/children/0/children/1/children/3', 'head_to'],
    ['番号の一部が同じ別の部品', '/body/children/01', undefined],
    ['帳票に直接置いた部品', '/body/children/2', undefined],
  ])('%s', (_title, path, id) => {
    expect(findPartAt(path, [header, address])?.id).toBe(id);
  });
});
