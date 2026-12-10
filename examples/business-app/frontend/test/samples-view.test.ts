import type { CatalogForm } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { previewZoomOf, samplesPdfPath, samplesPrintPath } from '../src/samples/samples-view.js';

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

describe('プリンタへ送る API の場所', () => {
  it('PDF と同じ指定に、設定したプリンタの名前を足す', () => {
    expect(samplesPrintPath({ form: FORM, version: 2, datasetId: 'batch' }, 1, 'label')).toBe(
      'api/samples/print?form=itemLabel&version=2&dataset=batch&labelSkip=1&printer=label',
    );
  });

  it('プリンタの名前は URL の値として符号化する', () => {
    expect(samplesPrintPath({ form: FORM, version: 2, datasetId: 'batch' }, 0, '事務所 2F&x')).toBe(
      'api/samples/print?form=itemLabel&version=2&dataset=batch&labelSkip=0&printer=%E4%BA%8B%E5%8B%99%E6%89%80+2F%26x',
    );
  });

  it('試し刷りのデータがないときは送れない', () => {
    expect(samplesPrintPath(undefined, 0, 'label')).toBeUndefined();
    expect(
      samplesPrintPath({ form: FORM, version: 2, datasetId: undefined }, 0, 'label'),
    ).toBeUndefined();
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
