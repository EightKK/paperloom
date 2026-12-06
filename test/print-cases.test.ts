import { describe, expect, it } from 'vitest';
// @ts-expect-error 型定義のないスクリプト（scripts/lib）を読み込む
import { printCheckCases } from '../scripts/lib/print-cases.mjs';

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
