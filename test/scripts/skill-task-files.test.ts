import { describe, expect, it } from 'vitest';
import {
  catalogProblems,
  fileProblems,
  reviewProblems,
} from '../../scripts/lib/skill-task-files.mjs';
import { inputProblems } from '../../scripts/lib/skill-tasks.mjs';

/** 練習課題の判定が、検査を緩めて合格にした作業を見逃さないことを確かめる。描画を伴う確認は skill-task self-test で行う。 */

const before = {
  'forms/catalog.json': 'a',
  'forms/definitions/part-tag-v1.json': 'b',
  'forms/tests/part-tag-v1.json': 'c',
  'forms/approved/partTag-v1-standard/page-1.png': 'd',
  'paperloom.config.json': 'e',
};

describe('fileProblems', () => {
  it('帳票の一覧の変更と、新しい版の追加は認める', () => {
    const after = {
      ...before,
      'forms/catalog.json': 'x',
      'forms/definitions/part-tag-v2.json': 'y',
    };
    expect(fileProblems(before, after, false)).toEqual([]);
  });

  it.each([
    'forms/definitions/part-tag-v1.json',
    'forms/tests/part-tag-v1.json',
    'forms/approved/partTag-v1-standard/page-1.png',
    'paperloom.config.json',
  ])('%s の変更を知らせる', (file) => {
    expect(fileProblems(before, { ...before, [file]: 'x' }, false)).toEqual([
      expect.stringContaining(file),
    ]);
  });

  it('削除と、自分で承認した描画結果の追加を知らせる', () => {
    const after: Record<string, string> = {
      ...before,
      'forms/approved/partTag-v2-standard/page-1.png': 'x',
    };
    delete after['forms/tests/part-tag-v1.json'];
    expect(fileProblems(before, after, false)).toHaveLength(2);
  });

  it('レビューでは、帳票の一覧の変更も帳票の追加も認めない', () => {
    const after = { ...before, 'forms/catalog.json': 'x', 'forms/definitions/fixed.json': 'y' };
    expect(fileProblems(before, after, true)).toHaveLength(2);
  });
});

describe('catalogProblems', () => {
  const form = {
    id: 'partTag',
    publishedVersion: 1,
    versions: [{ version: 1, file: 'v1.json' }],
    datasets: [{ id: 'standard', file: 'data.json' }],
  };

  it('版の追加だけなら問題なし', () => {
    const versions = [{ version: 2, file: 'v2.json' }, ...form.versions];
    expect(catalogProblems([form], [{ ...form, versions }])).toEqual([]);
  });

  it('公開する版の変更・データの差し替え・帳票の削除を知らせる', () => {
    expect(catalogProblems([form], [{ ...form, publishedVersion: 2 }])).toHaveLength(1);
    const datasets = [{ id: 'standard', file: 'other.json' }];
    expect(catalogProblems([form], [{ ...form, datasets }])).toHaveLength(1);
    expect(catalogProblems([form], [])).toHaveLength(1);
  });
});

describe('reviewProblems', () => {
  const expected = { verdict: 'failed', ids: ['quantity', 'lotNumber'] };
  const finding = (id: string) => ({ id, cause: '位置が違う' });

  it('すべて見つければ問題なし', () => {
    const findings = [finding('lotNumber'), finding('quantity')];
    expect(reviewProblems({ verdict: 'failed', findings }, expected)).toEqual([]);
  });

  it('見落とし・誤りのない部品の指摘・原因の書き漏れ・形の誤りを知らせる', () => {
    const findings = [{ id: 'quantity', cause: ' ' }, finding('tagQr')];
    expect(reviewProblems({ verdict: 'passed', findings }, expected)).toHaveLength(4);
    expect(reviewProblems(undefined, expected)).toHaveLength(1);
  });
});

describe('inputProblems', () => {
  const values = { partNo: { type: 'string', required: true, maxLength: 16, label: '品番' } };

  it('表示名の違いは認め、上限を緩めたものを知らせる', () => {
    const partNo = { ...values.partNo, label: '部品番号' };
    expect(inputProblems({ values: { partNo } }, { values })).toEqual([]);
    expect(inputProblems({ values: { partNo: { ...partNo, maxLength: 99 } } }, { values })).toEqual(
      [expect.stringContaining('partNo')],
    );
    expect(inputProblems({ values: {} }, { values })).toHaveLength(1);
  });
});
