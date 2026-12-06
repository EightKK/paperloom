import type { CatalogForm } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { previewZoomOf, samplesPdfPath } from '../src/samples/samples-view.js';

/** 帳票の見本の画面で使う値（サーバの PDF の場所と、画面での拡大率）。 */
const FORM = {
  id: 'itemLabel',
  title: '現品票',
  publishedVersion: 2,
  versions: [{ version: 2, file: 'definitions/item-label-v2.json' }],
  datasets: [{ id: 'batch', name: 'まとめて', file: 'data/item-label-batch.json' }],
} as CatalogForm;

describe('サーバの PDF の場所', () => {
  it('帳票・版・データと、ラベル用紙の使用済みの面の数を渡す', () => {
    expect(samplesPdfPath({ form: FORM, version: 2, datasetId: 'batch' }, 3)).toBe(
      'api/samples/pdf?form=itemLabel&version=2&dataset=batch&labelSkip=3',
    );
  });

  it('帳票を選んでいない・試し刷りのデータがないときは作れない', () => {
    expect(samplesPdfPath(undefined, 0)).toBeUndefined();
    expect(samplesPdfPath({ form: FORM, version: 2, datasetId: undefined }, 0)).toBeUndefined();
  });
});

describe('画面での拡大率', () => {
  it('幅 120mm より狭い用紙は2倍、それ以外と読み込み中は等倍', () => {
    expect(previewZoomOf(100)).toBe(2);
    expect(previewZoomOf(120)).toBe(1);
    expect(previewZoomOf(210)).toBe(1);
    expect(previewZoomOf(undefined)).toBe(1);
  });
});
