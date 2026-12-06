import { describe, expect, it } from 'vitest';
import {
  labelGridExtentOf,
  labelPositionOf,
  paginate,
  validateDefinition,
  type FormDefinition,
  type LabelSheetPagination,
} from '../src/index.js';
import { copy, labelSheetDefinition } from './fixtures.js';

function definitionOf(mutate: (d: Record<string, any>) => void = () => {}): FormDefinition {
  const definition = copy(labelSheetDefinition) as Record<string, any>;
  mutate(definition);
  const result = validateDefinition(definition);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

const records = (count: number) =>
  Array.from({ length: count }, (_, index) => ({ values: { code: `TAG-${index + 1}` } }));

describe('ラベル用紙（labelSheet）', () => {
  it('検証に通る', () => {
    expect(validateDefinition(labelSheetDefinition).issues).toEqual([]);
  });

  it('面の位置は across なら左から右、down なら上から下に並ぶ', () => {
    const pagination = definitionOf().pagination as LabelSheetPagination;
    expect(labelPositionOf(pagination, 0)).toEqual({ xMm: 25, yMm: 22 });
    expect(labelPositionOf(pagination, 1)).toEqual({ xMm: 105, yMm: 22 });
    expect(labelPositionOf(pagination, 2)).toEqual({ xMm: 25, yMm: 64 });
    const down = { ...pagination, order: 'down' as const };
    expect(labelPositionOf(down, 1)).toEqual({ xMm: 25, yMm: 64 });
    expect(labelGridExtentOf(pagination)).toEqual({ rightMm: 175, bottomMm: 272 });
  });

  it('1件を1面にし、用紙1枚の面の数ずつページに分ける。使用済みの面は飛ばす', () => {
    const pages = paginate(definitionOf(), records(13), { labelSkip: 3 });
    expect(pages.map((page) => page.labels?.length)).toEqual([9, 4]);
    const first = pages[0]!.labels![0]!;
    expect({ x: first.xMm, y: first.yMm }).toEqual({ x: 105, y: 64 });
    expect(first.scope.values.code).toBe('TAG-1');
    expect(first.scope.record).toEqual({ number: 1, count: 13 });
    expect(pages[1]!.labels![0]!.scope.page).toMatchObject({ number: 2, count: 2 });
  });

  it.each([Number.NaN, Number.POSITIVE_INFINITY, Number.NEGATIVE_INFINITY])(
    'labelSkip が有限の数でない（%s）ときは、飛ばさずに先頭の面から置く',
    (labelSkip) => {
      const pages = paginate(definitionOf(), records(13), { labelSkip });
      expect(pages.map((page) => page.labels?.length)).toEqual([12, 1]);
      expect(pages[0]!.labels![0]!.scope.values.code).toBe('TAG-1');
    },
  );

  it('印字データがなければページを作らない', () => {
    expect(paginate(definitionOf(), [], { labelSkip: 5 })).toEqual([]);
  });

  it('並びが用紙からはみ出すと layout.out_of_bounds、body がラベルより大きいとエラー', () => {
    const tooWide = copy(labelSheetDefinition) as Record<string, any>;
    tooWide.pagination.offsetXMm = 70;
    expect(validateDefinition(tooWide).issues.map(({ code, path }) => ({ code, path }))).toEqual([
      { code: 'layout.out_of_bounds', path: '/pagination' },
    ]);
    const bigBody = copy(labelSheetDefinition) as Record<string, any>;
    bigBody.body.widthMm = 90;
    expect(validateDefinition(bigBody).issues.map((issue) => issue.code)).toContain(
      'layout.out_of_bounds',
    );
  });
});

describe('桁枠（cells）', () => {
  it('cells を使う text に widthMm がなければ layout.size_required', () => {
    const definition = {
      formatVersion: 1,
      id: 'cellsTest',
      version: 1,
      title: '桁枠',
      paper: { widthMm: 100, heightMm: 50, marginMm: 5 },
      pagination: { mode: 'flow' },
      inputs: { values: { postalCode: { type: 'string' } } },
      body: {
        type: 'stack',
        children: [{ type: 'text', field: 'postalCode', cells: { count: 7, lineMm: 0.2 } }],
      },
    };
    expect(validateDefinition(definition).issues.map((issue) => issue.code)).toEqual([
      'layout.size_required',
    ]);
    (definition.body.children[0] as Record<string, unknown>).widthMm = 35;
    expect(validateDefinition(definition).issues).toEqual([]);
  });
});
