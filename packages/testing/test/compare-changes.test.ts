import {
  validateDefinition,
  type FormDefinition,
  type RenderTrace,
  type TraceEntry,
} from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import {
  changePlanSchema,
  compareChanges,
  formatChangeFinding,
  type ChangeAllowance,
  type RenderedForm,
} from '../src/index.js';

type Child = Record<string, unknown>;

const text = (extra: Child): Child => ({
  type: 'text',
  xMm: 5,
  yMm: 5,
  widthMm: 20,
  heightMm: 5,
  ...extra,
});
const QR: Child = {
  type: 'barcode',
  id: 'qr',
  symbology: 'qrcode',
  field: 'code',
  xMm: 40,
  yMm: 5,
  widthMm: 10,
  heightMm: 10,
};
const TITLE = text({ text: '現品票' });
const QUANTITY = text({ id: 'quantity', field: 'quantity', yMm: 20 });
const LINE: Child = { type: 'line', xMm: 0, yMm: 30, toXMm: 50, toYMm: 30 };
const CHILDREN = [TITLE, QUANTITY, QR, LINE];

function definitionOf(children: readonly Child[], extra: object = {}): FormDefinition {
  const result = validateDefinition({
    formatVersion: 1,
    id: 'label',
    version: 1,
    title: '現品票',
    paper: { widthMm: 100, heightMm: 60, marginMm: 0 },
    pagination: { mode: 'single' },
    inputs: {
      values: {
        code: { type: 'string', label: '番号' },
        lot: { type: 'string', label: 'ロット' },
        quantity: { type: 'number', label: '数量' },
      },
    },
    body: { type: 'box', children },
    ...extra,
  });
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

/** 定義どおりの位置に描いたことにした記録。実際に描いて比べることは、npm run baseline で確かめる。 */
function rendered(
  children: readonly Child[],
  {
    definition = {},
    trace = {},
    edit = (entry) => entry,
  }: {
    definition?: object;
    trace?: Partial<RenderTrace>;
    edit?: (entry: TraceEntry) => TraceEntry;
  } = {},
): RenderedForm {
  const entries = children.map((child, index): TraceEntry => {
    const number = (name: string) => Number(child[name] ?? 0);
    const [x, y] = [number('xMm'), number('yMm')];
    return edit({
      path: `/body/children/${index}`,
      type: child.type as TraceEntry['type'],
      ...(child.id === undefined ? {} : { componentId: child.id as string }),
      page: 1,
      recordIndex: 0,
      visible: true,
      ...(child.field === undefined ? {} : { sourceField: child.field as string }),
      ...(child.text === undefined ? {} : { displayText: child.text as string }),
      boundsMm: { x, y, width: number('widthMm'), height: number('heightMm') },
    });
  });
  const java: RenderTrace = {
    traceVersion: 1,
    renderer: 'java',
    formId: 'label',
    formVersion: 1,
    jobIndex: 0,
    includesValues: true,
    pageCount: 1,
    pageBreaks: [],
    entries,
    ...trace,
  };
  return { definition: definitionOf(children, definition), traces: [java] };
}

const before = rendered(CHILDREN);
/** 許していない違いを「操作 部品 属性」で並べる。 */
function rejected(after: RenderedForm, plan?: Parameters<typeof compareChanges>[2]) {
  const { findings } = compareChanges(before, after, plan);
  const names = findings
    .filter(({ isAllowed }) => !isAllowed)
    .map(({ operation, id, path, attribute }) =>
      [operation, id ?? path, attribute].filter(Boolean).join(' '),
    );
  return [...new Set(names)];
}
const allow = (...items: ChangeAllowance[]) => ({ allow: items });
const replaced = (from: Child, to: Child) => CHILDREN.map((child) => (child === from ? to : child));

describe('compareChanges', () => {
  it('同じ結果なら、違いを返さない', () => {
    expect(compareChanges(before, rendered(CHILDREN))).toEqual({
      findings: [],
      allowedRegions: [],
      protectedRegions: [],
      unusedAllowances: [],
      problems: [],
    });
  });

  it('前に部品を足しても、後ろの部品を別のものとみなさない', () => {
    const added = text({ text: '発注番号', yMm: 40 });
    expect(rejected(rendered([added, ...CHILDREN]))).toEqual(['add /body/children/0']);
    expect(rejected(rendered([TITLE, added, QUANTITY, QR, LINE]))).toEqual([
      'add /body/children/1',
    ]);
  });

  it('消した部品を、残った部品の変更とみなさない', () => {
    expect(rejected(rendered([QUANTITY, QR, LINE]))).toEqual(['remove /body/children/0']);
  });

  it.each<[string, Child, Child, string]>([
    ['文字', TITLE, { ...TITLE, text: '製品票' }, 'change /body/children/0 text'],
    ['参照元', QR, { ...QR, field: 'lot' }, 'change qr source'],
    ['位置', QUANTITY, { ...QUANTITY, xMm: 6 }, 'change quantity position'],
    ['大きさ', QR, { ...QR, widthMm: 11 }, 'change qr size'],
    ['線の色', LINE, { ...LINE, color: '#ff0000' }, 'change /body/children/3 style'],
    [
      '表示の条件',
      QUANTITY,
      { ...QUANTITY, when: { field: 'lot', isEmpty: false } },
      'change quantity visibility',
    ],
  ])('変えた属性を分けて知らせる：%s', (_name, from, to, expected) => {
    expect(rejected(rendered(replaced(from, to)))).toEqual([expected]);
  });

  it('T07：発注番号の追加だけを許したとき、数量の 1mm の移動を不合格にする', () => {
    const added = text({ id: 'purchaseOrder', text: '発注番号', yMm: 40 });
    const plan = allow({ operation: 'add', id: 'purchaseOrder' });
    expect(rejected(rendered([added, ...CHILDREN]), plan)).toEqual([]);
    const moved = replaced(QUANTITY, { ...QUANTITY, xMm: 6 });
    expect(rejected(rendered([added, ...moved]), plan)).toEqual(['change quantity position']);
  });

  it('文字の変更だけを許したとき、同じ部品の移動は不合格にする', () => {
    const plan = allow({ operation: 'change', path: '/body/children/0', attributes: ['text'] });
    const reworded = { ...TITLE, text: '製品票' };
    expect(rejected(rendered(replaced(TITLE, reworded)), plan)).toEqual([]);
    expect(rejected(rendered(replaced(TITLE, { ...reworded, yMm: 7 })), plan)).toEqual([
      'change /body/children/0 position',
    ]);
  });

  it('定義が同じでも、描いた結果の違いを知らせる', () => {
    const edit = (change: Partial<TraceEntry>) =>
      rejected(
        rendered(CHILDREN, {
          edit: (entry) => (entry.componentId === 'quantity' ? { ...entry, ...change } : entry),
        }),
      );
    expect(edit({ fontPt: 7 })).toEqual(['change quantity font']);
    expect(edit({ displayText: '1,250' })).toEqual(['change quantity text']);
    expect(edit({ overflowMm: { width: 1, height: 0 } })).toEqual(['change quantity overflow']);
    expect(edit({ page: 2 })).toEqual(['change quantity page']);
    expect(edit({ boundsMm: null })).toEqual(['change quantity position', 'change quantity size']);
    // 許す差（既定 0.1mm）ちょうどまでは同じとみなす。
    const bounds = { y: 20, width: 20, height: 5 };
    expect(edit({ boundsMm: { x: 5.1, ...bounds } })).toEqual([]);
    expect(edit({ boundsMm: { x: 5.11, ...bounds } })).toEqual(['change quantity position']);
  });

  it('ページ数の変化は、許す指定をしたときだけ通す', () => {
    const after = rendered(CHILDREN, { trace: { pageCount: 2 } });
    expect(compareChanges(before, after).findings).toMatchObject([
      { attribute: 'page', before: 1, after: 2, isAllowed: false },
    ]);
    expect(rejected(after, { allow: [], allowPageCountChange: true })).toEqual([]);
  });

  it('記録のない描画があれば、一致とみなさない', () => {
    expect(rejected({ ...rendered(CHILDREN), traces: [] })).toHaveLength(1);
  });

  it('用紙や入力の変更は、その項目を許したときだけ通す', () => {
    const paper = { widthMm: 100, heightMm: 61, marginMm: 0 };
    const after = rendered(CHILDREN, { definition: { paper } });
    expect(rejected(after)).toEqual(['change /paper definition']);
    expect(rejected(after, allow({ operation: 'change', path: '/paper' }))).toEqual([]);
  });
});

describe('保護した部品', () => {
  const protect = [{ id: 'qr' }];

  it('id を変えて保護を外そうとしても、不合格にする', () => {
    const after = rendered(replaced(QR, { ...QR, id: 'qr2' }));
    expect(rejected(after, { allow: [{ operation: 'add', id: 'qr2' }], protect })).toEqual([
      'remove qr',
    ]);
  });

  it('id を消して保護を外そうとしても、不合格にする', () => {
    const unnamed = Object.fromEntries(Object.entries(QR).filter(([name]) => name !== 'id'));
    const plan = { allow: [{ operation: 'add' as const, path: '/body/children/2' }], protect };
    expect(rejected(rendered(replaced(QR, unnamed)), plan)).toEqual(['remove qr']);
  });

  it('許可と保護が重なる指定と、ない部品の指定を誤りにする', () => {
    const plan = {
      allow: [
        { operation: 'change' as const, id: 'qr', attributes: ['size' as const] },
        { operation: 'remove' as const, id: 'nothing' },
      ],
      protect: [...protect, { path: '/body/children/9' }],
    };
    const { problems } = compareChanges(before, rendered(CHILDREN), plan);
    expect(problems).toHaveLength(3);
    expect(rejected(rendered(replaced(QR, { ...QR, widthMm: 11 })), plan)).toEqual([
      'change qr size',
    ]);
  });

  it('部品でない項目（/inputs など）も保護できる', () => {
    const settings = { allow: [], protect: [{ path: '/paper' }, { path: '/texts' }] };
    const unchanged = compareChanges(before, rendered(CHILDREN), settings);
    expect(unchanged.problems).toEqual([]);

    const paper = { widthMm: 100, heightMm: 61, marginMm: 0 };
    const after = rendered(CHILDREN, { definition: { paper } });
    expect(
      compareChanges(before, after, settings).findings.filter(({ path }) => path === '/paper'),
    ).toMatchObject([{ isAllowed: false, isProtected: true }]);

    const overlapping = {
      ...settings,
      ...allow({ operation: 'change', path: '/paper' }),
      protect: settings.protect,
    };
    const result = compareChanges(before, after, overlapping);
    expect(result.problems).toHaveLength(1);
    expect(result.findings.every(({ isAllowed }) => !isAllowed)).toBe(true);
  });

  it('枠ごと消す許可でも、中の保護した部品は消せない', () => {
    const boxed = rendered([
      { type: 'box', id: 'frame', xMm: 0, yMm: 0, widthMm: 60, heightMm: 40, children: [QR] },
    ]);
    const plan = { allow: [{ operation: 'remove' as const, id: 'frame' }], protect };
    const { findings, problems } = compareChanges(boxed, rendered([]), plan);
    expect(problems).toHaveLength(1);
    expect(findings.filter(({ isAllowed }) => !isAllowed)).toMatchObject([
      { operation: 'remove', id: 'qr', isProtected: true },
    ]);
  });
});

describe('画像を比べる範囲と、知らせ', () => {
  it('許した部品の、変更前と変更後の範囲を返す', () => {
    const after = rendered(replaced(QUANTITY, { ...QUANTITY, xMm: 8 }));
    const plan = {
      ...allow({ operation: 'change', id: 'quantity', attributes: ['position'] }),
      protect: [{ id: 'qr' }],
    };
    const { allowedRegions, protectedRegions } = compareChanges(before, after, plan);
    expect(allowedRegions.map(({ boundsMm }) => boundsMm.x)).toEqual([5, 8]);
    expect(protectedRegions.map(({ boundsMm }) => boundsMm.x)).toEqual([40, 40]);
  });

  it('足した部品の範囲に、変更前の同じ場所の別の部品を含めない', () => {
    const added = text({ id: 'new', text: '発注番号', yMm: 40 });
    const plan = allow({ operation: 'add', id: 'new' });
    const { allowedRegions } = compareChanges(before, rendered([added, ...CHILDREN]), plan);
    expect(allowedRegions.map(({ boundsMm }) => boundsMm.y)).toEqual([40]);
  });

  it('当てはまる違いのなかった許可を返す', () => {
    const plan = allow({ operation: 'change', id: 'quantity', attributes: ['text'] });
    expect(compareChanges(before, rendered(CHILDREN), plan).unusedAllowances).toEqual(plan.allow);
  });

  it('違いのなかった許可の範囲は、画像から除かない', () => {
    const plan = allow(
      { operation: 'change', id: 'quantity', attributes: ['text'] },
      { operation: 'change', id: 'qr', attributes: ['size'] },
    );
    const after = rendered(replaced(QR, { ...QR, widthMm: 11 }));
    const { allowedRegions, unusedAllowances } = compareChanges(before, after, plan);
    expect(allowedRegions.map(({ boundsMm }) => boundsMm.x)).toEqual([40, 40]);
    expect(unusedAllowances).toEqual([plan.allow[0]]);
  });

  it('ブラウザだけで描いたときは、ブラウザの記録から範囲を作る', () => {
    const inBrowser = (children: readonly Child[]) =>
      rendered(children, { trace: { renderer: 'browser' } });
    const plan = allow({ operation: 'change', path: '/body/children/0', attributes: ['text'] });
    const after = inBrowser(replaced(TITLE, { ...TITLE, text: '製品票' }));
    const { allowedRegions } = compareChanges(inBrowser(CHILDREN), after, plan);
    expect(allowedRegions.map(({ boundsMm }) => boundsMm.y)).toEqual([5, 5]);
  });

  it('帳票定義にない場所の記録を、黙って比較から外さない', () => {
    const edit = (entry: TraceEntry) =>
      entry.componentId === 'quantity' ? { ...entry, path: '/unknown' } : entry;
    expect(() => compareChanges(before, rendered(CHILDREN, { edit }))).toThrow('/unknown');
  });

  it('違いを1行で説明する', () => {
    const after = rendered(replaced(QR, { ...QR, field: 'lot' }));
    const { findings } = compareChanges(before, after, { allow: [], protect: [{ id: 'qr' }] });
    expect(findings.map(formatChangeFinding)).toEqual([
      '［保護］変更 qr /body/children/2：参照元（定義・1 件、{"field":"code"} → {"field":"lot"}）',
      '［保護］変更 qr /body/children/2：参照元（Java・1ページ・1 件、"code" → "lot"）',
    ]);
  });
});

describe('変更許可ファイルの形', () => {
  const valid = {
    planVersion: 1,
    name: '見本',
    form: 'label',
    fromVersion: 1,
    toVersion: 2,
    dataset: 'standard',
    allow: [],
  };
  const isValid = (extra: object) => changePlanSchema.safeParse({ ...valid, ...extra }).success;

  it('部品の変更には属性が要り、部品でない項目には書けない', () => {
    const attributes = ['text'];
    expect(isValid({})).toBe(true);
    expect(isValid({ allow: [{ operation: 'change', id: 'qr', attributes }] })).toBe(true);
    expect(isValid({ allow: [{ operation: 'change', path: '/inputs' }] })).toBe(true);
    expect(isValid({ allow: [{ operation: 'change', id: 'qr' }] })).toBe(false);
    expect(isValid({ allow: [{ operation: 'change', path: '/watermark' }] })).toBe(false);
    expect(isValid({ allow: [{ operation: 'change', path: '/inputs', attributes }] })).toBe(false);
    expect(isValid({ allow: [{ operation: 'add', id: 'qr', attributes }] })).toBe(false);
  });

  it('対象のない指定・同じ版どうし・書き間違えた項目を受け付けない', () => {
    expect(isValid({ allow: [{ operation: 'add' }] })).toBe(false);
    expect(isValid({ protect: [{ id: 'qr', path: '/body' }] })).toBe(false);
    expect(isValid({ toVersion: 1 })).toBe(false);
    expect(isValid({ alow: [] })).toBe(false);
  });
});
