import { describe, expect, it } from 'vitest';
import { validateCatalog } from '../src/index.js';

function catalogWith(datasets: readonly object[]): unknown {
  return {
    forms: [
      {
        id: 'label',
        title: 'ラベル',
        publishedVersion: 1,
        versions: [{ version: 1, file: 'label-v1.json' }],
        datasets,
      },
    ],
  };
}

describe('validateCatalog', () => {
  it('試し刷り用の印字データの id は、帳票の中で重ならない', () => {
    const result = validateCatalog(
      catalogWith([
        { id: 'basic', name: '基本', file: 'a.json' },
        { id: 'long', name: '長い値', file: 'b.json' },
        { id: 'basic', name: '基本（別）', file: 'c.json' },
      ]),
    );
    expect(result.ok).toBe(false);
    expect(result.issues).toMatchObject([
      { severity: 'error', code: 'catalog.duplicate_dataset', path: '/forms/0/datasets/2/id' },
    ]);
  });

  it('違う帳票なら、同じ id の印字データを置ける', () => {
    const form = {
      title: 'ラベル',
      publishedVersion: 1,
      versions: [{ version: 1, file: 'v1.json' }],
      datasets: [{ id: 'basic', name: '基本', file: 'a.json' }],
    };
    const result = validateCatalog({
      forms: [
        { ...form, id: 'label' },
        { ...form, id: 'slip' },
      ],
    });
    expect(result).toMatchObject({ ok: true, issues: [] });
  });
});
