import { describe, expect, it } from 'vitest';
import {
  generateSampleData,
  lintDefinition,
  validateDefinition,
  validateRecords,
} from '../src/index.js';
import { contentTargetsOf } from '../src/validation/content-targets.js';
import { copy, fixedRowsDefinition, flowDefinition } from './fixtures.js';
import { issueSummaryOf, validDefinitionOf } from './helpers.js';

/** 流し込み型の表（table）の列に、行の値で選ぶ画像を描く（列の image）。 */

const TABLE = '/body/children/1';
const FIGURE = {
  header: '図',
  field: 'figure',
  weight: 2,
  image: { heightMm: 46, fit: 'contain' },
};

/** 表の最後の列に画像を描く帳票。 */
function withFigure(column: Record<string, unknown> = {}) {
  const definition = copy(flowDefinition) as Record<string, any>;
  definition.inputs.lists.lines.fields.figure = { type: 'string', label: '作業の図' };
  definition.body.children[1].columns.push({ ...FIGURE, ...column });
  return definition;
}

const issuesOf = (definition: unknown) => issueSummaryOf(validateDefinition(definition).issues);

describe('列の image の検証', () => {
  it('高さと収め方は省略できる', () => {
    expect(issuesOf(withFigure())).toEqual([]);
    expect(issuesOf(withFigure({ image: {} }))).toEqual([]);
    expect(issuesOf(withFigure({ image: { heightMm: 450, fit: 'cover' } }))).toEqual([]);
  });

  it.each([{ heightMm: 0 }, { heightMm: 451 }, { fit: 'fill' }, { widthMm: 40 }, { src: 'a.png' }])(
    '%o は schema.invalid',
    (image) => {
      const result = validateDefinition(withFigure({ image }));
      expect(result.issues.map(({ code }) => code)).toEqual(['schema.invalid']);
      expect(result.issues[0]?.path).toContain(`${TABLE}/columns/2/image`);
    },
  );

  it('barcode と image は同時に指定できない', () => {
    expect(issuesOf(withFigure({ barcode: { symbology: 'code128' } }))).toEqual([
      `schema.exactly_one_of ${TABLE}/columns/2`,
    ]);
  });

  it('下段（lower）は、画像の列でも文字で描ける', () => {
    expect(issuesOf(withFigure({ lower: { header: '品名', field: 'name' } }))).toEqual([]);
  });

  it('一覧にない項目を指すと、その列の field を知らせる', () => {
    expect(issuesOf(withFigure({ field: 'photo' }))).toEqual([
      `reference.unknown_list_field ${TABLE}/columns/2/field`,
    ]);
  });

  it('fixedTable の列と、下段（lower）には書けない', () => {
    const fixed = copy(fixedRowsDefinition) as Record<string, any>;
    fixed.body.children[1].columns[0].image = {};
    expect(validateDefinition(fixed).issues.map(({ code }) => code)).toEqual(['schema.invalid']);
    const lower = { header: '図', field: 'figure', image: {} };
    expect(validateDefinition(withFigure({ lower })).issues.map(({ code }) => code)).toEqual([
      'schema.invalid',
    ]);
  });
});

describe('列の image の値', () => {
  const definition = validDefinitionOf(withFigure());

  function dataIssues(...figures: unknown[]) {
    const lines = figures.map((figure) => ({
      name: '穴あけ',
      amount: 1,
      ...(figure === undefined ? {} : { figure }),
    }));
    return issueSummaryOf(
      validateRecords(definition, { values: { title: '手順' }, lists: { lines } }).issues,
    );
  }

  it('画像のパスとして確かめ、描く文字としては確かめない', () => {
    const { images, texts } = contentTargetsOf(definition);
    expect(images).toEqual([{ kind: 'list', list: 'lines', field: 'figure' }]);
    expect(texts.map(({ source }) => source)).not.toContainEqual(images[0]);
  });

  it('値が空の行は確かめない', () => {
    expect(dataIssues('figures/step-1.png', '', null, undefined)).toEqual([]);
  });

  it('相対パスの形でない値は、行の場所を付けてエラーにする', () => {
    expect(dataIssues('figures/step-1.png', '../secret.png', 'https://example.com/a.png')).toEqual([
      'data.invalid_asset_path /lists/lines/1/figure',
      'data.invalid_asset_path /lists/lines/2/figure',
    ]);
  });

  it('最大長の印字データでは、基のデータの最初の行の値を使う', () => {
    const base = {
      values: { title: '手順' },
      lists: { lines: [{ name: '穴あけ', amount: 1, figure: 'figures/step-1.png' }] },
    };
    const data = generateSampleData(definition, { base });
    const figures = new Set(data.lists?.lines?.map(({ figure }) => figure));
    expect(figures).toEqual(new Set(['figures/step-1.png']));
    expect(validateRecords(definition, data).issues).toEqual([]);
  });

  it('文字を描かないので、文字の大きさの点検では知らせない', () => {
    expect(lintDefinition(definition)).toEqual([]);
  });
});
