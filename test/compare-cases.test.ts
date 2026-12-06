import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
// @ts-expect-error 型定義のないスクリプト（scripts/lib）を読み込む
import { listCompareCases } from '../scripts/lib/compare-cases.mjs';

/**
 * compare-renderers がブラウザと Java で比べる組（帳票の版と試し刷りのデータ）。
 * SKILL の手順で版を上げても公開版（publishedVersion）は変えないので、公開版だけを比べると
 * 新しい版は Java と突き合わされない。また、--only の書き間違いで1件も比べずに成功していた。
 */
const FORMS = join('srv', 'forms');

const catalog = {
  forms: [
    {
      id: 'itemLabel',
      title: '現品票',
      publishedVersion: 1,
      versions: [
        { version: 1, file: 'definitions/item-label-v1.json' },
        { version: 2, file: 'definitions/item-label-v2.json' },
      ],
      datasets: [
        { id: 'batch', name: 'まとめて', file: 'data/item-label-batch.json' },
        { id: 'long', name: '長い', file: 'data/item-label-long.json' },
      ],
    },
    {
      id: 'waybill',
      title: '送り状',
      publishedVersion: 1,
      versions: [{ version: 1, file: 'definitions/waybill-v1.json' }],
      datasets: [{ id: 'standard', name: '標準', file: 'data/waybill.json' }],
    },
    {
      id: 'noData',
      title: 'データのない帳票',
      publishedVersion: 1,
      versions: [{ version: 1, file: 'definitions/no-data-v1.json' }],
    },
  ],
};

type CompareCase = { name: string; query: string; definition: string; data: string };

describe('listCompareCases', () => {
  it('公開版だけでなく、すべての版とデータの組を比べる', () => {
    const cases: CompareCase[] = listCompareCases(catalog, FORMS, []);
    expect(cases.map((testCase) => testCase.name)).toEqual([
      'itemLabel-v1-batch',
      'itemLabel-v1-long',
      'itemLabel-v2-batch',
      'itemLabel-v2-long',
      'waybill-v1-standard',
    ]);
    expect(cases[2]).toEqual({
      name: 'itemLabel-v2-batch',
      query: 'form=itemLabel&version=2&dataset=batch',
      definition: join(FORMS, 'definitions/item-label-v2.json'),
      data: join(FORMS, 'data/item-label-batch.json'),
    });
  });

  it('--only の帳票だけにする', () => {
    const cases: CompareCase[] = listCompareCases(catalog, FORMS, ['waybill']);
    expect(cases.map((testCase) => testCase.name)).toEqual(['waybill-v1-standard']);
  });

  it.each([
    ['書き間違い', ['itemlabel']],
    ['ファイル名', ['item-label-v2.json']],
    ['試し刷りのデータがない帳票', ['noData']],
    ['一部だけ合わない', ['waybill', 'typo']],
  ])('--only に比べられない帳票（%s）があれば、指定できる id を挙げて失敗にする', (_, only) => {
    expect(() => listCompareCases(catalog, FORMS, only)).toThrow(/itemLabel、waybill/);
    expect(() => listCompareCases(catalog, FORMS, only)).toThrow(only.at(-1));
  });

  it('比べる組が1つもなければ失敗にする', () => {
    expect(() => listCompareCases({ forms: [catalog.forms[2]] }, FORMS, [])).toThrow(
      '比べる組がありません',
    );
  });
});
