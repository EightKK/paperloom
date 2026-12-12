import { describe, expect, it } from 'vitest';
import { collectDiagnostics } from '../src/index.js';

/**
 * 大きさの決まった帳票（single・fixedRows・labelSheet）で、描ける領域（ラベル用紙では1面）からはみ出した部品を
 * render.page_overflow として返すことを確かめる。画面の大きさを持たない環境なので、要素の位置（mm）を直接与える。
 */

const PX_PER_MM = 96 / 25.4;

interface BoxMm {
  readonly top: number;
  readonly left: number;
  readonly width: number;
  readonly height: number;
}

/** 要素の画面上の位置と大きさを mm で与える。 */
function place(element: Element, box: BoxMm): void {
  const rect = {
    x: box.left * PX_PER_MM,
    y: box.top * PX_PER_MM,
    left: box.left * PX_PER_MM,
    top: box.top * PX_PER_MM,
    width: box.width * PX_PER_MM,
    height: box.height * PX_PER_MM,
    right: (box.left + box.width) * PX_PER_MM,
    bottom: (box.top + box.height) * PX_PER_MM,
  };
  Object.defineProperty(element, 'getBoundingClientRect', {
    configurable: true,
    value: () => ({ ...rect, toJSON: () => rect }),
  });
}

function element(root: ParentNode, selector: string): Element {
  const found = root.querySelector(selector);
  if (found === null) throw new Error(`${selector} がありません`);
  return found;
}

/** 100×60mm の用紙1枚（余白 0）。中身の HTML と、部品の場所ごとの位置を受け取る。 */
function pagedSheet(
  content: string,
  boxes: Readonly<Record<string, BoxMm>>,
  sheetClass = 'pl-sheet--paged',
): HTMLElement {
  const root = document.createElement('div');
  root.innerHTML = `<section class="pl-sheet ${sheetClass}"><div class="pl-sheet__content"><div class="pl-box" data-pl-path="/body">${content}</div></div></section>`;
  place(element(root, '.pl-sheet__content'), { top: 0, left: 0, width: 100, height: 60 });
  place(element(root, '[data-pl-path="/body"]'), { top: 0, left: 0, width: 100, height: 60 });
  for (const [path, box] of Object.entries(boxes)) {
    place(element(root, `[data-pl-path="${path}"]`), box);
  }
  return root;
}

/** heightMm 10 の stack（y = 50mm）に、高さ 6mm の文字を間 0.5mm で3つ並べた帳票（外部のレビューの再現）。 */
const STACK_OF_LOTS = `<div class="pl-stack" data-pl-path="/body/children/0">
  <div class="pl-text" data-pl-path="/body/children/0/children/0"></div>
  <div class="pl-text" data-pl-path="/body/children/0/children/1"></div>
  <div class="pl-text" data-pl-path="/body/children/0/children/2"></div>
</div>`;

const STACK_OF_LOTS_BOXES = {
  '/body/children/0': { top: 50, left: 0, width: 80, height: 10 },
  '/body/children/0/children/0': { top: 50, left: 0, width: 80, height: 6 },
  '/body/children/0/children/1': { top: 56.5, left: 0, width: 80, height: 6 },
  '/body/children/0/children/2': { top: 63, left: 0, width: 80, height: 6 },
};

describe('collectDiagnostics の render.page_overflow', () => {
  it('描ける領域の下にはみ出した部品を、エラーとして部品ごとに返す', () => {
    const root = pagedSheet(STACK_OF_LOTS, STACK_OF_LOTS_BOXES);
    expect(collectDiagnostics(root)).toEqual([
      {
        severity: 'error',
        code: 'render.page_overflow',
        path: '/body/children/0/children/1',
        message:
          '用紙の描ける領域から、下に約 2.5mm はみ出しています。はみ出した部分は印刷されません',
      },
      {
        severity: 'error',
        code: 'render.page_overflow',
        path: '/body/children/0/children/2',
        message:
          '用紙の描ける領域から、下に約 9mm はみ出しています。はみ出した部分は印刷されません',
      },
    ]);
  });

  it('はみ出した部品の中にはみ出した子があれば、いちばん内側の部品だけを返す', () => {
    const root = pagedSheet(
      `<div class="pl-box" data-pl-path="/body/children/0">
        <div class="pl-text" data-pl-path="/body/children/0/children/0"></div>
        <div class="pl-text" data-pl-path="/body/children/0/children/1"></div>
      </div>
      <div class="pl-box" data-pl-path="/body/children/1">
        <div class="pl-text" data-pl-path="/body/children/1/children/0"></div>
      </div>`,
      {
        '/body/children/0': { top: 50, left: 0, width: 40, height: 20 },
        '/body/children/0/children/0': { top: 50, left: 0, width: 40, height: 5 },
        '/body/children/0/children/1': { top: 58, left: 0, width: 40, height: 5 },
        '/body/children/1': { top: 40, left: 90, width: 20, height: 10 },
        '/body/children/1/children/0': { top: 40, left: 90, width: 5, height: 5 },
      },
    );
    expect(collectDiagnostics(root).map(({ path, message }) => ({ path, message }))).toEqual([
      {
        path: '/body/children/0/children/1',
        message:
          '用紙の描ける領域から、下に約 3mm はみ出しています。はみ出した部分は印刷されません',
      },
      {
        path: '/body/children/1',
        message:
          '用紙の描ける領域から、右に約 10mm はみ出しています。はみ出した部分は印刷されません',
      },
    ]);
  });

  it('上・左にはみ出した長さも返す', () => {
    const root = pagedSheet('<div class="pl-row" data-pl-path="/body/children/0"></div>', {
      '/body/children/0': { top: -1.24, left: -2, width: 20, height: 5 },
    });
    expect(collectDiagnostics(root).map(({ message }) => message)).toEqual([
      '用紙の描ける領域から、上に約 1.2mm・左に約 2mm はみ出しています。はみ出した部分は印刷されません',
    ]);
  });

  // 拡大した画面では、getBoundingClientRect の位置と大きさは拡大した後の長さで、offsetWidth は拡大する前の
  // 長さで返る（CSS の zoom も transform の scale も、Chrome で確かめた）。
  it.each([
    ['CSS の zoom（作例の画面）で2倍', 2],
    ['transform の scale（帳票プレビュー）で半分', 0.5],
  ])('画面で拡大・縮小して見せている帳票（%s）では、用紙の上の長さに戻して返す', (_, scale) => {
    const root = pagedSheet('<div class="pl-text" data-pl-path="/body/children/0"></div>', {
      '/body/children/0': { top: 55 * scale, left: 0, width: 80 * scale, height: 6 * scale },
    });
    const content = element(root, '.pl-sheet__content');
    place(content, { top: 0, left: 0, width: 100 * scale, height: 60 * scale });
    place(element(root, '[data-pl-path="/body"]'), {
      top: 0,
      left: 0,
      width: 100 * scale,
      height: 60 * scale,
    });
    Object.defineProperty(content, 'offsetWidth', { configurable: true, value: 100 * PX_PER_MM });
    expect(collectDiagnostics(root).map(({ message }) => message)).toEqual([
      '用紙の描ける領域から、下に約 1mm はみ出しています。はみ出した部分は印刷されません',
    ]);
  });

  it('描ける領域の端ちょうどまでの部品と、計測の丸めの幅（0.1mm）までのはみ出しは返さない', () => {
    const root = pagedSheet(STACK_OF_LOTS, {
      '/body/children/0': { top: 42, left: 0, width: 100, height: 18 },
      '/body/children/0/children/0': { top: 42, left: 0, width: 100, height: 6 },
      '/body/children/0/children/1': { top: 48, left: 0, width: 100, height: 6 },
      '/body/children/0/children/2': { top: 54, left: 0, width: 100.09, height: 6.09 },
    });
    expect(collectDiagnostics(root)).toEqual([]);
  });

  it('ラベル用紙では、ラベル1面からのはみ出しを返す', () => {
    const root = document.createElement('div');
    root.innerHTML = `<section class="pl-sheet pl-sheet--paged"><div class="pl-sheet__content">
      <div class="pl-label"><div class="pl-box" data-pl-path="/body"><div class="pl-text" data-pl-path="/body/children/0"></div></div></div>
      <div class="pl-label"><div class="pl-box" data-pl-path="/body"><div class="pl-text" data-pl-path="/body/children/0"></div></div></div>
    </div></section>`;
    place(element(root, '.pl-sheet__content'), { top: 0, left: 0, width: 210, height: 297 });
    const [first, second] = Array.from(root.querySelectorAll('.pl-label'));
    place(first!, { top: 0, left: 0, width: 70, height: 40 });
    place(second!, { top: 0, left: 70, width: 70, height: 40 });
    place(element(first!, '[data-pl-path="/body"]'), { top: 0, left: 0, width: 70, height: 40 });
    place(element(second!, '[data-pl-path="/body"]'), { top: 0, left: 70, width: 70, height: 40 });
    // 1面目は収まり、2面目は面の下に 4mm はみ出す（用紙の中には収まっている）。
    place(element(first!, '[data-pl-path="/body/children/0"]'), {
      top: 30,
      left: 5,
      width: 60,
      height: 10,
    });
    place(element(second!, '[data-pl-path="/body/children/0"]'), {
      top: 34,
      left: 75,
      width: 60,
      height: 10,
    });
    expect(collectDiagnostics(root)).toEqual([
      {
        severity: 'error',
        code: 'render.page_overflow',
        path: '/body/children/0',
        message: 'ラベル1面から、下に約 4mm はみ出しています。はみ出した部分は印刷されません',
      },
    ]);
  });

  it('ページや件が違っても、同じ部品のはみ出しは1件にまとめる', () => {
    const root = document.createElement('div');
    for (const top of [55, 58]) {
      const sheet = pagedSheet('<div class="pl-text" data-pl-path="/body/children/0"></div>', {
        '/body/children/0': { top, left: 0, width: 10, height: 10 },
      });
      root.append(...Array.from(sheet.children));
    }
    expect(collectDiagnostics(root).map(({ path, message }) => ({ path, message }))).toEqual([
      {
        path: '/body/children/0',
        message:
          '用紙の描ける領域から、下に約 5mm はみ出しています。はみ出した部分は印刷されません',
      },
    ]);
  });

  it('flow の帳票は確かめない（ページの境で次のページへ続ける）', () => {
    const root = pagedSheet(STACK_OF_LOTS, STACK_OF_LOTS_BOXES, 'pl-sheet--flow');
    expect(collectDiagnostics(root)).toEqual([]);
  });

  it('line（線の太さの分だけ広げた SVG）と、表の列の場所は確かめない', () => {
    const root = pagedSheet(
      `<svg class="pl-shape" data-pl-path="/body/children/0"></svg>
      <div class="pl-fixed-table" data-pl-path="/body/children/1">
        <div class="pl-barcode" data-pl-path="/body/children/1/columns/2"></div>
      </div>`,
      {
        // 下端の線（y = 60mm、太さ 0.4mm）の SVG は、描ける領域の下に 0.2mm 出る。
        '/body/children/0': { top: 59.8, left: 0, width: 100, height: 0.4 },
        '/body/children/1': { top: 30, left: 0, width: 100, height: 40 },
        '/body/children/1/columns/2': { top: 62, left: 50, width: 20, height: 5 },
      },
    );
    expect(collectDiagnostics(root).map(({ path }) => path)).toEqual(['/body/children/1']);
  });
});

it('補正で余白に入っても用紙内なら通し、用紙から欠けると部品を知らせる', () => {
  const root = pagedSheet('<div data-pl-path="/body/children/0"></div>', {
    '/body/children/0': { left: 80, top: 0, width: 20, height: 5 },
  });
  place(element(root, '.pl-sheet'), { top: -2, left: -2, width: 104, height: 64 });
  root.style.setProperty('--pl-print-offset-x', '2mm');
  expect(collectDiagnostics(root)).toEqual([]);
  root.style.setProperty('--pl-print-offset-x', '3mm');
  expect(collectDiagnostics(root)).toMatchObject([
    { code: 'render.page_overflow', path: '/body/children/0' },
  ]);
});

it.each(['stroke', 'fill'])('親から調べても補正で欠けた本体の%sを知らせる', (kind) => {
  const root = pagedSheet('', {});
  root.className = 'pl-document';
  const parent = document.createElement('div');
  parent.append(root);
  place(element(root, '.pl-sheet'), { top: 0, left: 0, width: 100, height: 60 });
  root.style.setProperty('--pl-print-offset-x', '-1mm');
  expect(collectDiagnostics(parent)).toEqual([]);
  const body = element(root, '.pl-box') as HTMLElement;
  if (kind === 'stroke') body.innerHTML = '<svg class="pl-box__stroke"></svg>';
  else body.style.backgroundColor = '#000000';
  expect(collectDiagnostics(parent)).toMatchObject([
    { path: '/body', message: expect.stringContaining('印字位置補正') },
  ]);
  expect(collectDiagnostics(root)).toEqual(collectDiagnostics(parent));
});
