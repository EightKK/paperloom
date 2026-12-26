import { validateDefinition } from '@paperloom/core';
import { flushPromises, mount } from '@vue/test-utils';
import { describe, expect, it } from 'vitest';
import { collectDiagnostics, PaperloomDocument } from '../src/index.js';

/** 画面の大きさを持たない環境なので、計測値を直接与える。 */
function withSize(
  element: HTMLElement,
  size: Partial<Record<'clientWidth' | 'clientHeight' | 'scrollWidth' | 'offsetHeight', number>>,
) {
  for (const [name, value] of Object.entries(size)) {
    Object.defineProperty(element, name, { configurable: true, value });
  }
}

function textBox(text: string): {
  root: HTMLElement;
  container: HTMLElement;
  content: HTMLElement;
} {
  const root = document.createElement('div');
  root.innerHTML = `<div data-pl-path="/body/children/0" data-pl-check="overflow"><span>${text}</span></div>`;
  const container = root.firstElementChild as HTMLElement;
  return { root, container, content: container.firstElementChild as HTMLElement };
}

describe('collectDiagnostics', () => {
  it('枠より大きい文字を render.text_overflow として返す', () => {
    const { root, container, content } = textBox(
      'とても長い品名のサンプルとても長い品名のサンプル',
    );
    withSize(container, { clientWidth: 100, clientHeight: 20 });
    withSize(content, { scrollWidth: 150, offsetHeight: 20 });
    expect(collectDiagnostics(root)).toEqual([
      {
        severity: 'warning',
        code: 'render.text_overflow',
        path: '/body/children/0',
        message: '文字が枠に収まっていません：「とても長い品名のサンプルとても長い品名の…」',
      },
    ]);
  });

  it('収まっている文字は問題にしない', () => {
    const { root, container, content } = textBox('短い');
    withSize(container, { clientWidth: 100, clientHeight: 20 });
    withSize(content, { scrollWidth: 100, offsetHeight: 20 });
    expect(collectDiagnostics(root)).toEqual([]);
  });

  it('高さを決めない shrink の文字も、縮小の下限で幅に収まらなければ知らせる', async () => {
    const definition = validateDefinition({
      ...{ formatVersion: 1, id: 'autoHeight', version: 1, title: '高さなし' },
      ...{ paper: { widthMm: 100, heightMm: 50, marginMm: 5 }, pagination: { mode: 'flow' } },
      inputs: { values: { name: { type: 'string' } } },
      body: {
        type: 'stack',
        children: [
          { type: 'text', field: 'name', fit: 'shrink' },
          { type: 'text', field: 'name' },
        ],
      },
    });
    if (!definition.ok) throw new Error(JSON.stringify(definition.issues));
    const wrapper = mount(PaperloomDocument, {
      props: { definition: definition.value, records: [{ values: { name: '長い名前' } }] },
    });
    await flushPromises();
    for (const element of wrapper.element.querySelectorAll('.pl-text')) {
      withSize(element as HTMLElement, { clientWidth: 100, clientHeight: 20 });
      withSize(element.firstElementChild as HTMLElement, { scrollWidth: 150, offsetHeight: 20 });
    }
    // 折り返す文字は、高さが文字に合わせて伸びるので確かめない。
    expect(collectDiagnostics(wrapper.element as HTMLElement)).toMatchObject([
      { code: 'render.text_overflow', path: '/body/children/0' },
    ]);
  });

  it('同じ部品の同じ問題は1件にまとめる', () => {
    const root = document.createElement('div');
    root.innerHTML = [1, 2]
      .map(
        () =>
          '<div data-pl-path="/body/children/1"><div data-pl-error-code="render.barcode_invalid" data-pl-error-message="不正"></div></div>',
      )
      .join('');
    expect(collectDiagnostics(root)).toHaveLength(1);
  });

  it('ページや行ごとに文字が違っても、同じ部品のはみ出しは最初の1件にまとめる', () => {
    const root = document.createElement('div');
    for (const text of ['一行目の長い品名', '二行目の長い品名', '三行目の長い品名']) {
      const { container, content } = textBox(text);
      withSize(container, { clientWidth: 50, clientHeight: 20 });
      withSize(content, { scrollWidth: 150, offsetHeight: 20 });
      root.append(container);
    }
    expect(collectDiagnostics(root)).toEqual([
      {
        severity: 'warning',
        code: 'render.text_overflow',
        path: '/body/children/0',
        message: '文字が枠に収まっていません：「一行目の長い品名」',
      },
    ]);
  });

  it('はみ出す長さが違っても、同じ row のはみ出しは1件にまとめる', () => {
    const root = document.createElement('div');
    root.innerHTML =
      '<div class="pl-row" data-pl-path="/body/children/3"></div><div class="pl-row" data-pl-path="/body/children/3"></div>';
    const [first, second] = Array.from(root.children) as HTMLElement[];
    withSize(first!, { clientWidth: 600, scrollWidth: 640 });
    withSize(second!, { clientWidth: 600, scrollWidth: 700 });
    expect(collectDiagnostics(root)).toHaveLength(1);
  });

  it('子が幅に収まらない row を render.row_overflow として返す', () => {
    const root = document.createElement('div');
    root.innerHTML = '<div class="pl-row" data-pl-path="/body/children/3"></div>';
    withSize(root.firstElementChild as HTMLElement, { clientWidth: 600, scrollWidth: 640 });
    expect(collectDiagnostics(root).map(({ code, path }) => ({ code, path }))).toEqual([
      { code: 'render.row_overflow', path: '/body/children/3' },
    ]);
  });
});
