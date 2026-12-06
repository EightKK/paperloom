import { describe, expect, it } from 'vitest';
import {
  columnCellsOf,
  formatValue,
  generateSampleData,
  hasLowerCells,
  lintDefinition,
  validateDefinition,
  validateRecords,
  type TableComponent,
} from '../src/index.js';
import { copy, fixedRowsDefinition, flowDefinition } from './fixtures.js';

/**
 * 表の列の下段（lower、2段の明細）。上段（列そのもの）と同じく、参照・書式・文字の検証、試験データの生成、
 * 点検の対象にする。fixtures の表は children[1]、一覧 lines の項目は name・amount。
 */

type Mutate = (definition: Record<string, any>) => void;

function issuesOf(base: unknown, mutate: Mutate) {
  const definition = copy(base) as Record<string, any>;
  mutate(definition);
  return validateDefinition(definition).issues.map(({ code, path }) => ({ code, path }));
}

/** 2つの表のどちらでも同じ結果になることを確かめる。 */
const tables = [
  ['table', flowDefinition],
  ['fixedTable', fixedRowsDefinition],
] as const;

describe('下段（lower）の形', () => {
  it.each(tables)('%s の列に下段を書ける', (_, base) => {
    expect(
      issuesOf(base, (definition) => {
        definition.inputs.lists.lines.fields.code = { type: 'string' };
        definition.body.children[1].columns[0].lower = {
          header: '品名',
          field: 'code',
          align: 'right',
          prefix: '(',
          suffix: ')',
          emptyText: '-',
        };
      }),
    ).toEqual([]);
  });

  it.each(tables)('%s の下段には、幅・バーコード・hideRepeated を書けない', (_, base) => {
    for (const extra of [{ widthMm: 10 }, { weight: 1 }, { barcode: { symbology: 'code128' } }]) {
      expect(
        issuesOf(base, (definition) => {
          definition.body.children[1].columns[0].lower = {
            header: '品名',
            field: 'name',
            ...extra,
          };
        }),
      ).toEqual([{ code: 'schema.invalid', path: '/body/children/1/columns/0/lower' }]);
    }
  });

  it('fit は fixedTable の下段にだけ書ける（table のセルは折り返す）', () => {
    const lower = { header: '品名', field: 'name', fit: 'wrapShrink' };
    expect(
      issuesOf(fixedRowsDefinition, (definition) => {
        definition.body.children[1].columns[1].lower = lower;
      }),
    ).toEqual([]);
    expect(
      issuesOf(flowDefinition, (definition) => {
        definition.body.children[1].columns[1].lower = lower;
      }),
    ).toEqual([{ code: 'schema.invalid', path: '/body/children/1/columns/1/lower' }]);
  });
});

describe('下段（lower）の参照と書式の検証', () => {
  it.each(tables)('%s：一覧にない項目・$ の参照・ない文言を、下段の場所で知らせる', (_, base) => {
    expect(
      issuesOf(base, (definition) => {
        definition.body.children[1].columns[0].lower = {
          header: '$text.missing',
          field: 'missing',
        };
        definition.body.children[1].columns[1].lower = { header: '金額', field: '$page.number' };
      }),
    ).toEqual([
      { code: 'reference.unknown_list_field', path: '/body/children/1/columns/0/lower/field' },
      { code: 'reference.invalid_syntax', path: '/body/children/1/columns/1/lower/field' },
      { code: 'reference.unknown_text', path: '/body/children/1/columns/0/lower/header' },
    ]);
  });

  it.each(tables)('%s：下段の書式の名前と、値の型に合うかを確かめる', (_, base) => {
    expect(
      issuesOf(base, (definition) => {
        definition.body.children[1].columns[0].lower = {
          header: '品名',
          field: 'name',
          format: 'yen',
        };
        definition.body.children[1].columns[1].lower = {
          header: '金額',
          field: 'amount',
          format: { type: 'date', pattern: 'M/d' },
        };
      }),
    ).toEqual([
      { code: 'reference.unknown_format', path: '/body/children/1/columns/0/lower/format' },
      { code: 'reference.format_type_mismatch', path: '/body/children/1/columns/1/lower/format' },
    ]);
  });
});

describe('下段（lower）の値の検証と試験データ', () => {
  function definitionWithLower(mutate: Mutate = () => undefined) {
    const input = copy(flowDefinition) as Record<string, any>;
    input.inputs.lists.lines.fields.shippedOn = { type: 'date' };
    input.inputs.lists.lines.fields.note = { type: 'string', maxLength: 3 };
    input.body.children[1].columns[0].lower = { header: '備考', field: 'note' };
    input.body.children[1].columns[1].lower = {
      header: '出荷日',
      field: 'shippedOn',
      format: { type: 'date', pattern: 'M/d' },
    };
    mutate(input);
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    return definition.value;
  }

  it('下段の値の文字が書体にないと、data.unsupported_character（上段と同じ）', () => {
    const result = validateRecords(definitionWithLower(), {
      lists: { lines: [{ name: 'A', amount: 1, note: '𠮷' }] },
    });
    expect(result.issues.map(({ code, path }) => ({ code, path }))).toEqual([
      { code: 'data.unsupported_character', path: '/lists/lines/0/note' },
    ]);
  });

  it('試験データは、下段の項目も最大の長さで作り、下段の日付の書式に合わせる', () => {
    const line = generateSampleData(definitionWithLower()).lists?.lines?.[0];
    expect(line?.note).toHaveLength(3);
    const shown = formatValue(line?.shippedOn ?? null, {
      format: { type: 'date', pattern: 'M/d' },
    });
    // 数字の月と日は、2桁になる日を選ぶ（いちばん幅の広い表示）。
    expect(shown).toMatch(/^1[0-2]\/[1-3]\d$/u);
  });
});

describe('下段（lower）の点検', () => {
  it('fixedTable の下段も縮小するので、縮小の下限を知らせる（clip の段は知らせない）', () => {
    const input = copy(fixedRowsDefinition) as Record<string, any>;
    const columns = input.body.children[1].columns;
    columns[0].fit = 'clip';
    columns[1].fit = 'clip';
    columns[0].lower = { header: '品名', field: 'name' };
    columns[1].lower = { header: '金額', field: 'amount', fit: 'clip' };
    const definition = validateDefinition(input);
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    expect(lintDefinition(definition.value).map(({ code, path }) => ({ code, path }))).toEqual([
      { code: 'lint.small_font', path: '/body/children/1/columns/0/lower/fit' },
    ]);
  });
});

describe('columnCellsOf・hasLowerCells', () => {
  const lower = { header: '品名', field: 'name' };
  const table: TableComponent = {
    type: 'table',
    source: 'lines',
    columns: [
      { header: 'コード', field: 'code', weight: 1, lower },
      { header: '数量', field: 'quantity', weight: 1 },
    ],
  };

  it('上段・下段の順に、列からの場所と一緒に返す', () => {
    const [first, second] = table.columns;
    expect(columnCellsOf(first!)).toEqual([
      { cell: first, pointer: '' },
      { cell: lower, pointer: '/lower' },
    ]);
    expect(columnCellsOf(second!)).toEqual([{ cell: second, pointer: '' }]);
  });

  it('下段のある列が1つでもあれば2段の明細', () => {
    expect(hasLowerCells(table)).toBe(true);
    expect(hasLowerCells({ ...table, columns: [table.columns[1]!] })).toBe(false);
  });
});
