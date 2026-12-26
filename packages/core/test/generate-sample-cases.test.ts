import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import {
  generateSampleCases,
  paginate,
  validateDefinition,
  validateRecords,
  type FormData,
  type SampleCases,
} from '../src/index.js';
import {
  copy,
  fixedRowsDefinition,
  flowDefinition,
  labelDefinition,
  labelSheetDefinition,
} from './fixtures.js';

const BASE: FormData = { values: { code: 'LOT-1', quantity: 5, issuedOn: '2026-04-01' } };

function casesOf(input: unknown, base: FormData = {}, seed = 1): SampleCases {
  const definition = validateDefinition(input);
  if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
  const result = generateSampleCases(definition.value, { base, seed });
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

const idsOf = ({ valid }: SampleCases, rule: string) =>
  valid.filter((item) => item.rule === rule).map(({ id }) => id);

describe('generateSampleCases の正常系', () => {
  it('1ページ20行の売上明細で、0・1・19・20・21・40・41 行と、そのページ数を作る', () => {
    const read = (path: string) =>
      JSON.parse(readFileSync(new URL(`../../../samples/${path}`, import.meta.url), 'utf8'));
    const cases = casesOf(read('definitions/sales-ledger-v1.json'), read('data/sales-ledger.json'));
    const rows = cases.valid.filter(({ rule }) => rule === 'rows');
    expect(
      rows.map(({ records, expectedPages }) => [records[0]?.lists?.lines?.length, expectedPages]),
    ).toEqual([
      [0, 1],
      [1, 1],
      [19, 1],
      [20, 1],
      [21, 2],
      [40, 2],
      [41, 3],
    ]);
  });

  it('maxRows を超える行数は作らず、maxRows の行数を加える', () => {
    const input = copy(fixedRowsDefinition) as Record<string, any>;
    input.inputs.lists.lines.maxRows = 8;
    expect(idsOf(casesOf(input), 'rows')).toEqual([
      'rows-0',
      'rows-1',
      'rows-4',
      'rows-5',
      'rows-6',
      'rows-8',
    ]);
  });

  it('flow の帳票は 0・1・最大の行数にし、ページ数は決めない', () => {
    const cases = casesOf(flowDefinition);
    expect(idsOf(cases, 'rows')).toEqual(['rows-0', 'rows-1', 'rows-30']);
    expect(cases.valid.every(({ expectedPages }) => expectedPages === undefined)).toBe(true);
  });

  it('ラベル用紙の面の数の前後と、途中の面からの開始を作る', () => {
    const cases = casesOf(labelSheetDefinition, BASE);
    const slots = cases.valid.filter(({ rule }) => rule === 'slots');
    expect(slots.map(({ id, expectedPages }) => [id, expectedPages])).toEqual([
      ['slots-1', 1],
      ['slots-11', 1],
      ['slots-12', 1],
      ['slots-13', 2],
      ['slots-12-skip-1', 2],
      ['slots-2-skip-11', 2],
    ]);
  });

  it('想定するページ数が、ページ分割の結果と同じ', () => {
    for (const input of [labelDefinition, fixedRowsDefinition, labelSheetDefinition]) {
      const definition = validateDefinition(input);
      if (!definition.ok) throw new Error('定義の誤り');
      const base = input === fixedRowsDefinition ? {} : BASE;
      for (const { records, labelSkip, expectedPages } of casesOf(input, base).valid) {
        expect(paginate(definition.value, records, { labelSkip })).toHaveLength(
          expectedPages ?? -1,
        );
      }
    }
  });

  it('上限の長さの文字を作り、バーコードの項目は基の値のままにする', () => {
    const input = copy(labelDefinition) as Record<string, any>;
    input.inputs.values.name = { type: 'string', maxLength: 7 };
    input.body.children.push({
      type: 'text',
      field: 'name',
      xMm: 2,
      yMm: 32,
      widthMm: 60,
      heightMm: 5,
    });
    for (const { records } of casesOf(input, BASE).valid.filter(({ rule }) => rule === 'text')) {
      expect([...String(records[0]?.values?.name)]).toHaveLength(7);
      expect(records[0]?.values?.code).toBe('LOT-1');
    }
  });

  it('同じ seed からは同じデータ、別の seed からは別の文字ができる', () => {
    expect(casesOf(flowDefinition, {}, 3)).toEqual(casesOf(flowDefinition, {}, 3));
    const mixedOf = (seed: number) =>
      casesOf(flowDefinition, {}, seed).valid.find(({ id }) => id === 'text-mixed')?.records;
    expect(mixedOf(3)).not.toEqual(mixedOf(4));
  });

  it('必須の項目に値を入れられないときは、その理由を返す', () => {
    const definition = validateDefinition(labelDefinition);
    if (!definition.ok) throw new Error('定義の誤り');
    const result = generateSampleCases(definition.value);
    expect(result.ok ? [] : result.issues.map(({ code }) => code)).toEqual([
      'data.missing_required',
    ]);
  });
});

describe('generateSampleCases の条件', () => {
  function withConditions(...conditions: unknown[]): unknown {
    const input = copy(labelDefinition) as Record<string, any>;
    conditions.forEach((when) => {
      input.body.children.push({ type: 'rect', xMm: 0, yMm: 0, widthMm: 5, heightMm: 5, when });
    });
    return input;
  }

  it('ほかの規則で試せない条件を、満たすデータと満たさないデータで補う', () => {
    const cases = casesOf(
      withConditions({
        all: [
          { field: 'quantity', greaterOrEqual: 100 },
          { field: 'issuedOn', lessThan: '2020-01-01' },
        ],
      }),
      BASE,
    );
    expect(cases.unmetConditions).toEqual([]);
    const [branch] = cases.valid.filter(({ rule }) => rule === 'branch');
    expect(branch?.records.map(({ values }) => [values?.quantity, values?.issuedOn])).toEqual([
      [100, '2019-12-31'],
    ]);
  });

  it('成り立たない条件は、作れなかったものとして知らせる', () => {
    const cases = casesOf(
      withConditions({
        all: [
          { field: 'quantity', lessThan: 1 },
          { field: 'quantity', greaterThan: 2 },
        ],
      }),
      BASE,
    );
    expect(cases.unmetConditions).toEqual([{ path: '/body/children/3/when', outcome: true }]);
  });

  it('行の書式と明細の条件も、行の値で試す', () => {
    const input = copy(flowDefinition) as Record<string, any>;
    input.inputs.lists.lines.detailWhen = { field: 'name', notEquals: '小計' };
    input.body.children[1].rowStyles = [
      { when: { field: 'name', equals: '小計' }, bold: true },
      { when: { field: 'amount', lessThan: -10 }, color: '#ff0000' },
    ];
    const cases = casesOf(input);
    expect(cases.unmetConditions).toEqual([]);
    const rows = cases.valid
      .filter(({ rule }) => rule === 'branch')
      .flatMap(({ records }) => records.flatMap(({ lists }) => lists?.lines ?? []));
    expect(rows.some(({ name }) => name === '小計')).toBe(true);
    expect(rows.some(({ amount }) => typeof amount === 'number' && amount < -10)).toBe(true);
  });
});

describe('generateSampleCases の異常系', () => {
  it('項目ごとに1か所だけを誤らせ、想定した診断だけになる', () => {
    const input = copy(labelDefinition) as Record<string, any>;
    Object.assign(input.inputs.values, {
      name: { type: 'string', maxLength: 5 },
      weight: { type: 'number', min: 0, max: 10 },
      photo: { type: 'string' },
    });
    input.inputs.lists = {
      lines: { maxRows: 2, fields: { note: { type: 'string', required: true } } },
    };
    input.body.children.push(
      { type: 'text', field: 'name', xMm: 2, yMm: 32, widthMm: 60, heightMm: 5 },
      { type: 'image', field: 'photo', xMm: 60, yMm: 2, widthMm: 5, heightMm: 5 },
    );
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const { invalid } = casesOf(input, BASE);
    expect(
      new Set(invalid.flatMap(({ expectedIssues }) => expectedIssues.map(({ code }) => code))),
    ).toEqual(
      new Set([
        'data.type_mismatch',
        'data.missing_required',
        'data.too_long',
        'data.out_of_range',
        'data.too_many_rows',
        'data.unknown_field',
        'data.unknown_list',
        'data.invalid_asset_path',
        'data.barcode_invalid',
        'data.unsupported_character',
      ]),
    );
    for (const { id, record, expectedIssues } of invalid) {
      const issues = validateRecords(definition.value, record).issues;
      expect([id, issues.map(({ code, path }) => ({ code, path }))]).toEqual([id, expectedIssues]);
    }
  });

  it('表の列の画像は、基のデータの値を使い、画像のパスを誤らせた1件を作る', () => {
    const input = copy(flowDefinition) as Record<string, any>;
    input.inputs.lists.lines.fields.figure = { type: 'string' };
    input.body.children[1].columns.push({ header: '図', field: 'figure', weight: 1, image: {} });
    const base = {
      values: { title: '手順' },
      lists: { lines: [{ name: '穴あけ', amount: 1, figure: 'figures/step-1.png' }] },
    };
    const { valid, invalid } = casesOf(input, base);
    const figures = valid.flatMap(({ records }) =>
      records.flatMap(({ lists }) => lists?.lines?.map(({ figure }) => figure) ?? []),
    );
    // 空は、省略できる項目を空にした1件の値。
    expect(new Set(figures)).toEqual(new Set(['figures/step-1.png', '']));
    const wrong = invalid.flatMap(({ expectedIssues }) => expectedIssues);
    expect(wrong).toContainEqual({
      code: 'data.invalid_asset_path',
      path: '/lists/lines/0/figure',
    });
  });
});
