import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { printCheckCases, printPagesCases } from '../../scripts/lib/print-cases.mjs';

/**
 * print-check が描く組。以前は組を手で書き写していて、帳票の一覧に足した版やデータ（itemLabel v1 の longText など）を
 * 確かめないまま成功と出していた。今は一覧から組を作り、期待するページ数の書き漏れと書き残しを失敗にする。
 */
const CATALOG_CASES = [
  { name: 'itemLabel-v1-batch', query: 'form=itemLabel&version=1&dataset=batch' },
  { name: 'itemLabel-v1-longText', query: 'form=itemLabel&version=1&dataset=longText' },
];

describe('printCheckCases', () => {
  it('帳票の一覧の組に、期待するページ数を付ける', () => {
    const result = printCheckCases(CATALOG_CASES, {
      'itemLabel-v1-batch': 3,
      'itemLabel-v1-longText': 1,
    });
    expect(result).toEqual({
      cases: [
        { name: 'itemLabel-v1-batch', query: 'form=itemLabel&version=1&dataset=batch', pages: 3 },
        {
          name: 'itemLabel-v1-longText',
          query: 'form=itemLabel&version=1&dataset=longText',
          pages: 1,
        },
      ],
      missing: [],
      unknown: [],
    });
  });

  it('期待するページ数のない組は、描かずに書き漏れとして返す', () => {
    const result = printCheckCases(CATALOG_CASES, { 'itemLabel-v1-batch': 3 });
    expect(result.cases.map((testCase: { name: string }) => testCase.name)).toEqual([
      'itemLabel-v1-batch',
    ]);
    expect(result.missing).toEqual(['itemLabel-v1-longText']);
  });

  it('帳票の一覧にない組の期待は、書き残しとして返す', () => {
    const result = printCheckCases(CATALOG_CASES, {
      'itemLabel-v1-batch': 3,
      'itemLabel-v1-longText': 1,
      'itemLabel-v9-batch': 1,
    });
    expect(result.unknown).toEqual(['itemLabel-v9-batch']);
  });

  it('組の名前が Object.prototype の名前でも、期待するページ数があるとは見なさない', () => {
    const result = printCheckCases([{ name: 'toString', query: 'form=toString' }], {});
    expect(result.missing).toEqual(['toString']);
  });
});

describe('printPagesCases', () => {
  it('ブラウザと Java で確かめる組を、割り当てたフォルダのファイルを開く組にする', () => {
    const cases = printPagesCases(
      {
        cases: [
          {
            name: 'tallTableRow',
            definition: 'tall-table-row.json',
            data: 'tall-table-row-data.json',
            pages: 3,
          },
        ],
      },
      '/print-pages/',
    );
    expect(cases).toEqual([
      {
        name: 'tallTableRow',
        query:
          'definition=%2Fprint-pages%2Ftall-table-row.json&data=%2Fprint-pages%2Ftall-table-row-data.json',
        pages: 3,
      },
    ]);
  });

  it('ファイル名の % や # は、別のファイルを指さないようにエスケープする', () => {
    const [testCase] = printPagesCases(
      { cases: [{ name: 'a', definition: '100%#a.json', data: 'a?.json', pages: 1 }] },
      '/print-pages/',
    );
    const params = new URLSearchParams(testCase?.query);
    expect(params.get('definition')).toBe('/print-pages/100%25%23a.json');
    expect(params.get('data')).toBe('/print-pages/a%3F.json');
  });

  it('リポジトリの組は、ページ数とページごとの印の数が合っている', () => {
    const printPages = JSON.parse(
      readFileSync(new URL('../rendering/print-pages/cases.json', import.meta.url), 'utf8'),
    ) as {
      cases: { name: string; pages: number; markersPerPage: number[] }[];
    };
    for (const testCase of printPages.cases) {
      expect(testCase.markersPerPage, testCase.name).toHaveLength(testCase.pages);
    }
  });
});
