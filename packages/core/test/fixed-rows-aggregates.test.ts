import { describe, expect, it } from 'vitest';
import {
  paginate,
  resolveFieldValue,
  validateDefinition,
  validateRecords,
  type FormDefinition,
} from '../src/index.js';
import { copy, fixedRowsDefinition, flowDefinition, labelDefinition } from './fixtures.js';

function issuesOf(definition: unknown) {
  return validateDefinition(definition).issues.map(({ code, path }) => ({ code, path }));
}

function validDefinition(input: unknown): FormDefinition {
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

describe('明細の行の条件（detailWhen）', () => {
  function withDetailWhen(detailWhen: unknown) {
    const definition = copy(fixedRowsDefinition) as Record<string, any>;
    definition.inputs.lists.lines.fields.kind = { type: 'string' };
    definition.inputs.lists.lines.detailWhen = detailWhen;
    return definition;
  }

  it('満たす行だけを $list・$page の合計と件数に数え、表には全部の行を描く', () => {
    const definition = validDefinition(withDetailWhen({ field: 'kind', isEmpty: true }));
    const records = validateRecords(definition, {
      lists: {
        lines: [
          { name: 'A', amount: 10 },
          { name: '小計', amount: 10, kind: 'subtotal' },
          { name: 'B', amount: 5 },
        ],
      },
    });
    if (!records.ok) throw new Error('印字データが正しくありません');
    const [page] = paginate(definition, records.value);
    expect(page!.scope.page!.rows).toHaveLength(3);
    expect(
      ['$list.lines.count', '$list.lines.sum.amount', '$page.sum.amount'].map((reference) =>
        resolveFieldValue(reference, page!.scope),
      ),
    ).toEqual([2, 15, 15]);
  });

  it('一覧の項目を条件にすると検証に通る', () => {
    expect(issuesOf(withDetailWhen({ not: { field: 'kind', in: ['subtotal'] } }))).toEqual([]);
  });

  it('一覧にない項目・$ で始まる参照・形の誤りを、inputs の中の場所で知らせる', () => {
    expect(issuesOf(withDetailWhen({ field: 'missing', equals: 'a' }))).toEqual([
      { code: 'reference.unknown_list_field', path: '/inputs/lists/lines/detailWhen/field' },
    ]);
    expect(issuesOf(withDetailWhen({ all: [{ field: '$page.number', equals: 1 }] }))).toEqual([
      { code: 'reference.invalid_syntax', path: '/inputs/lists/lines/detailWhen/all/0/field' },
    ]);
    expect(issuesOf(withDetailWhen({ field: 'kind' }))).toEqual([
      { code: 'schema.exactly_one_of', path: '/inputs/lists/lines/detailWhen' },
    ]);
  });
});

describe('最終ページか（$page.isLast）', () => {
  it('fixedRows では最後のページだけ true', () => {
    const definition = validDefinition(copy(fixedRowsDefinition));
    const rows = Array.from({ length: 7 }, (_, index) => ({ name: `N${index}`, amount: 1 }));
    const pages = paginate(definition, [{ lists: { lines: rows } }]);
    expect(pages.map((page) => resolveFieldValue('$page.isLast', page.scope))).toEqual([
      false,
      true,
    ]);
  });

  it('when の条件に使える（single でも使え、flow では使えない）', () => {
    const slip = copy(fixedRowsDefinition) as Record<string, any>;
    slip.body.children[2].when = { field: '$page.isLast', equals: true };
    expect(issuesOf(slip)).toEqual([]);

    const label = copy(labelDefinition) as Record<string, any>;
    label.body.children[0].when = { field: '$page.isLast', equals: true };
    expect(issuesOf(label)).toEqual([]);

    const flow = copy(flowDefinition) as Record<string, any>;
    flow.body.children[0].when = { field: '$page.isLast', equals: true };
    expect(issuesOf(flow)).toEqual([
      { code: 'reference.page_value_not_available', path: '/body/children/0/when/field' },
    ]);
  });

  it('数値の書式を当てても型の警告にしない（真偽値で、数値ではないため書式は効かない）', () => {
    const slip = copy(fixedRowsDefinition) as Record<string, any>;
    slip.body.children[0] = {
      type: 'text',
      field: '$page.isLast',
      format: { type: 'date', pattern: 'yyyy' },
      xMm: 0,
      yMm: 0,
      widthMm: 20,
      heightMm: 5,
    };
    expect(issuesOf(slip)).toEqual([]);
  });
});

describe('同じ値の省略（hideRepeated）', () => {
  it('fixedTable の列にだけ書ける', () => {
    const slip = copy(fixedRowsDefinition) as Record<string, any>;
    slip.body.children[1].columns[0].hideRepeated = true;
    expect(issuesOf(slip)).toEqual([]);

    const flow = copy(flowDefinition) as Record<string, any>;
    flow.body.children[1].columns[0].hideRepeated = true;
    expect(issuesOf(flow)).toEqual([
      { code: 'schema.invalid', path: '/body/children/1/columns/0' },
    ]);
  });
});
