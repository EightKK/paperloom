import { describe, expect, it } from 'vitest';
import { validateDefinition, validateRecords, type FormDefinition } from '../src/index.js';
import { copy, labelDefinition } from './fixtures.js';

/** 印字データの値で選ぶ画像（image の field）。 */

function withImage(image: Record<string, unknown>) {
  const definition = copy(labelDefinition) as Record<string, any>;
  definition.inputs.values.photo = { type: 'string', label: '写真' };
  definition.body.children.push({
    type: 'image',
    xMm: 50,
    yMm: 2,
    widthMm: 18,
    heightMm: 18,
    ...image,
  });
  return definition;
}

function issuesOf(definition: unknown) {
  return validateDefinition(definition).issues.map(({ code, path }) => ({ code, path }));
}

describe('image の field の検証', () => {
  it('inputs.values の項目を指せば検証に通る', () => {
    expect(issuesOf(withImage({ field: 'photo' }))).toEqual([]);
  });

  it('src と field はどちらか1つだけ', () => {
    expect(issuesOf(withImage({ field: 'photo', src: 'images/a.png' }))).toEqual([
      { code: 'schema.exactly_one_of', path: '/body/children/3' },
    ]);
    expect(issuesOf(withImage({}))).toEqual([
      { code: 'schema.exactly_one_of', path: '/body/children/3' },
    ]);
  });

  it('inputs にない項目・$ で始まる参照は使えない', () => {
    expect(issuesOf(withImage({ field: 'missing' }))).toEqual([
      { code: 'reference.unknown_field', path: '/body/children/3/field' },
    ]);
    expect(issuesOf(withImage({ field: '$text.logo' }))).toEqual([
      { code: 'reference.invalid_syntax', path: '/body/children/3/field' },
    ]);
  });
});

describe('画像の値の検証（印字データ）', () => {
  const result = validateDefinition(withImage({ field: 'photo' }));
  if (!result.ok) throw new Error('画像の帳票定義が不正です');
  const definition: FormDefinition = result.value;

  function dataIssues(photo: unknown) {
    return validateRecords(definition, { values: { code: 'A', photo } }).issues.map(
      ({ code, path, severity }) => ({ code, path, severity }),
    );
  }

  it('相対パスの画像なら問題ない。空なら描かないので確かめない', () => {
    expect(dataIssues('photos/2026/ncr-01.JPG')).toEqual([]);
    expect(dataIssues('')).toEqual([]);
    expect(dataIssues(null)).toEqual([]);
  });

  it.each(['https://example.com/a.png', '../secret.png', '/abs/a.png', 'a.gif', 'C:\\a.png'])(
    '%s はエラー（ライブラリから外の場所を読ませない）',
    (photo) => {
      expect(dataIssues(photo)).toEqual([
        { code: 'data.invalid_asset_path', path: '/values/photo', severity: 'error' },
      ]);
    },
  );
});
