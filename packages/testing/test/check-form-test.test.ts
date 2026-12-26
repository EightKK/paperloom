import {
  validateDefinition,
  type FormDefinition,
  type RenderTrace,
  type TraceEntry,
} from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import {
  checkFormTest,
  formatFormTestFailure,
  type FormTest,
  type FormTestAssertion,
  type FormTestInput,
} from '../src/index.js';

/** 記録は手で組み立てる。描いた結果の記録で確かめることは、npm run form-test で行う。 */
const definition = definitionOf({
  formatVersion: 1,
  id: 'sample',
  version: 1,
  title: '見本',
  paper: { widthMm: 210, heightMm: 297, marginMm: 10 },
  pagination: { mode: 'fixedRows', list: 'lines', rowsPerPage: 2 },
  inputs: {
    values: { name: { type: 'string', label: '名前' } },
    lists: { lines: { fields: { code: { type: 'string', label: '番号' } } } },
  },
  body: {
    type: 'box',
    children: [
      { type: 'text', id: 'title', xMm: 0, yMm: 0, widthMm: 30, heightMm: 5, field: 'name' },
      {
        type: 'text',
        xMm: 0,
        yMm: 10,
        widthMm: 30,
        heightMm: 5,
        text: '次頁へ続く',
        when: { field: '$page.isLast', equals: false },
      },
      {
        type: 'fixedTable',
        id: 'lines',
        xMm: 0,
        yMm: 30,
        source: 'lines',
        rowHeightMm: 8,
        columns: [{ header: '番号', field: 'code', widthMm: 30 }],
      },
    ],
  },
});
const TITLE = '/body/children/0';
const NEXT = '/body/children/1';
const CELL = '/body/children/2/columns/0';

const entries: TraceEntry[] = [
  text(TITLE, 1, '甲', { componentId: 'title', sourceField: 'name', fontPt: 5.5 }),
  text(TITLE, 2, '甲', { componentId: 'title', sourceField: 'name' }),
  text(NEXT, 1, '次頁へ続く'),
  { path: NEXT, type: 'text', page: 2, recordIndex: 0, visible: false, hiddenReason: 'condition' },
  cell(0, 1, 'A'),
  cell(1, 1, ''),
  cell(2, 2, 'B'),
  { ...cell(2, 2, 'B'), continued: true },
];
const trace: RenderTrace = {
  traceVersion: 1,
  renderer: 'java',
  formId: 'sample',
  formVersion: 1,
  jobIndex: 0,
  includesValues: true,
  pageCount: 2,
  pageBreaks: [],
  entries,
};

function definitionOf(input: unknown): FormDefinition {
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

function text(path: string, page: number, displayText: string, extra: Partial<TraceEntry> = {}) {
  const entry: TraceEntry = {
    path,
    type: 'text',
    page,
    recordIndex: 0,
    visible: true,
    value: displayText,
    displayText,
    fontPt: 10,
    boundsMm: { x: 10, y: 20, width: 30, height: 5 },
    ...extra,
  };
  return entry;
}

function cell(rowIndex: number, page: number, displayText: string): TraceEntry {
  return text(CELL, page, displayText, { type: 'cell', rowIndex, sourceField: 'code' });
}

function check(
  assertions: FormTestAssertion[],
  { test, ...input }: Partial<Omit<FormTestInput, 'test'>> & { test?: Partial<FormTest> } = {},
) {
  return checkFormTest({
    test: {
      testVersion: 1,
      name: '見本のテスト',
      form: 'sample',
      version: 1,
      dataset: 'standard',
      assertions,
      ...test,
    },
    definition,
    trace,
    disclosesValues: true,
    ...input,
  });
}
const codesOf = (...args: Parameters<typeof check>) => check(...args).failures.map((f) => f.code);

describe('checkFormTest', () => {
  it('期待値どおりなら、違いを返さない', () => {
    const assertions: FormTestAssertion[] = [
      { id: 'title', page: 1, value: '甲', text: '甲', sourceField: 'name' },
      { path: TITLE, page: 2, boundsMm: { x: 10.3, y: 19.7 } },
      { path: NEXT, page: 1, text: '次頁へ続く' },
      { path: NEXT, page: 2, visible: false },
      { id: 'lines', part: '/columns/0', rowIndex: 2, text: 'B' },
    ];
    expect(check(assertions, { test: { pageCount: 2 } })).toEqual({ failures: [], unmeasured: 0 });
  });

  it.each<[string, FormTestAssertion, string]>([
    ['値', { id: 'title', page: 1, value: '乙' }, 'value'],
    ['数と文字を区別する', { id: 'title', page: 1, value: 1 }, 'value'],
    ['表示した文字', { id: 'title', page: 1, text: '乙' }, 'text'],
    ['参照元', { id: 'title', page: 1, sourceField: 'code' }, 'source_field'],
    ['参照元のない部品', { path: NEXT, page: 1, sourceField: 'name' }, 'source_field'],
    ['位置', { id: 'title', page: 1, boundsMm: { x: 10.31 } }, 'bounds'],
    ['位置の許す差', { id: 'title', page: 1, boundsMm: { x: 10.2 }, toleranceMm: 0.1 }, 'bounds'],
    ['文字の大きさ', { id: 'title', page: 1, minFontPt: 6 }, 'min_font'],
    ['隠れるはずが描いた', { path: NEXT, page: 1, visible: false }, 'visible'],
    ['描くはずが隠れた', { path: NEXT, page: 2, visible: true }, 'visible'],
    ['隠れたものの文字', { path: NEXT, page: 2, text: '次頁へ続く' }, 'visible'],
    ['数', { path: CELL, count: 4 }, 'count'],
  ])('違いを見つける：%s', (_name, assertion, code) => {
    expect(codesOf([assertion])).toEqual([code]);
  });

  it('非表示を確かめるとき、定義にない部品を合格にしない', () => {
    expect(codesOf([{ id: 'tilte', page: 2, visible: false }])).toEqual(['unknown_target']);
    expect(codesOf([{ path: '/body/children/9', visible: false }])).toEqual(['unknown_target']);
    expect(codesOf([{ id: 'lines', part: '/columns/1', visible: false }])).toEqual([
      'unknown_target',
    ]);
  });

  it('定義にあっても、指定したページや行になければ合格にしない', () => {
    expect(codesOf([{ path: NEXT, page: 3, visible: false }])).toEqual(['not_found']);
    expect(codesOf([{ path: CELL, rowIndex: 3, text: 'B' }])).toEqual(['not_found']);
  });

  it('対象が複数あるときは、ページや行か count を指定しなければ失敗にする', () => {
    expect(codesOf([{ id: 'title', text: '甲' }])).toEqual(['ambiguous']);
    expect(codesOf([{ path: NEXT, visible: false }])).toEqual(['ambiguous']);
    expect(codesOf([{ id: 'title', count: 2, text: '甲' }])).toEqual([]);
  });

  it('count を指定したときは、対象のすべてを確かめる', () => {
    expect(codesOf([{ id: 'title', count: 2, minFontPt: 6 }])).toEqual(['min_font']);
  });

  it('行を、文字の有無で分けて数える。前のページの続きは数えない', () => {
    expect(codesOf([{ path: CELL, count: 3 }])).toEqual([]);
    expect(codesOf([{ path: CELL, isEmpty: true, count: 1 }])).toEqual([]);
    expect(codesOf([{ path: CELL, isEmpty: false, count: 2 }])).toEqual([]);
  });

  it('帳票のすべての文字の大きさと、ページ数を確かめる', () => {
    const { failures } = check([{ path: CELL, count: 3 }], {
      test: { pageCount: 1, minFontPt: 6 },
    });
    expect(failures).toMatchObject([
      { code: 'page_count', expected: 1, actual: 2 },
      { code: 'min_font', id: 'title', position: { page: 1 }, expected: 6, actual: 5.5 },
    ]);
  });

  it('別の帳票か別の版の記録は、中身を比べずに失敗にする', () => {
    expect(codesOf([{ id: 'title', page: 1, text: '乙' }], { test: { version: 2 } })).toEqual([
      'form_mismatch',
    ]);
  });

  it('値を含めずに記録したものや、測れなかったものを、一致とみなさない', () => {
    const entry: TraceEntry = {
      path: TITLE,
      type: 'text',
      page: 1,
      recordIndex: 0,
      visible: true,
      boundsMm: null,
      fontPt: null,
    };
    const unknown = { trace: { ...trace, entries: [entry] } };
    const target = { path: TITLE };
    expect(codesOf([{ ...target, value: '甲' }], unknown)).toEqual(['undetermined']);
    expect(codesOf([{ ...target, text: '甲' }], unknown)).toEqual(['undetermined']);
    expect(codesOf([{ ...target, isEmpty: true, count: 1 }], unknown)).toEqual(['undetermined']);
    expect(codesOf([{ ...target, boundsMm: { x: 1 } }], unknown)).toEqual(['undetermined']);
    expect(codesOf([{ ...target, minFontPt: 6 }], unknown)).toEqual(['undetermined']);
  });

  it('ブラウザで描いた flow の帳票では、ページと位置の検査を数だけ返し、ほかは確かめる', () => {
    const flow: RenderTrace = {
      ...trace,
      renderer: 'browser',
      pageCount: null,
      entries: [{ ...text(TITLE, 1, '甲', { componentId: 'title' }), page: null, boundsMm: null }],
    };
    const result = check(
      [
        { id: 'title', page: 1, text: '乙' },
        { id: 'title', boundsMm: { x: 1 } },
        { id: 'title', text: '乙' },
      ],
      { trace: flow, test: { pageCount: 1 } },
    );
    expect(result.unmeasured).toBe(3);
    expect(result.failures).toMatchObject([{ code: 'text', assertionIndex: 2 }]);
  });
});

describe('失敗の説明', () => {
  const assertion = { id: 'title', page: 2, text: '乙', description: '名前' };

  it('テスト名・版・データ・ページ・id・場所・期待値と実測値を出す', () => {
    expect(check([assertion]).failures.map(formatFormTestFailure)).toEqual([
      '見本のテスト（sample v1・standard・java） title /body/children/0（2ページ・1件目）［名前］：' +
        '表示した文字が違います（期待 "乙"・実際 "甲"）',
    ]);
  });

  it('値を出す指定がなければ、値を失敗にも説明にも含めない', () => {
    const { failures } = check([assertion], { disclosesValues: undefined });
    expect(failures).toMatchObject([{ code: 'text', isRedacted: true }]);
    const output = JSON.stringify(failures) + failures.map(formatFormTestFailure).join('');
    expect(output).not.toMatch(/甲|乙/);
  });
});
