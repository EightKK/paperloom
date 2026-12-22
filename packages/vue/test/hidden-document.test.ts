import { mount, type VueWrapper } from '@vue/test-utils';
import { validateDefinition, type FormDefinition, type Issue } from '@paperloom/core';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { PaperloomDocument, waitUntilReady } from '../src/index.js';
import { copy, labelDefinition, settle } from './helpers.js';

/**
 * 隠した状態（display: none のタブなど）で描いた帳票。隠れている間は大きさが 0 になり、文字の縮小も
 * はみ出しの診断もできないので、描画の完了とせず、表示したときに計り直すことを確かめる。
 *
 * happy-dom は文字を並べないので、大きさを置き換える：枠の幅は 100px、文字の幅は1文字 10px。
 * 隠れている間は、ブラウザと同じくどの要素も 0 で、箱（getClientRects）を持たない。
 */

const FRAME_WIDTH_PX = 100;
const CHAR_WIDTH_PX = 10;
const LONG_CODE = 'ABCDEFGHIJKLMNOPQRST';

let isHidden = false;
let observers: { readonly target: Element; readonly notify: () => void }[] = [];
let wrapper: VueWrapper | undefined;

class FakeResizeObserver {
  constructor(private readonly callback: () => void) {}
  observe(target: Element): void {
    observers.push({ target, notify: this.callback });
  }
  unobserve(): void {}
  disconnect(): void {
    observers = observers.filter((entry) => entry.notify !== this.callback);
  }
}

function measure(name: 'clientWidth' | 'scrollWidth', value: (element: HTMLElement) => number) {
  vi.spyOn(HTMLElement.prototype, name, 'get').mockImplementation(function (this: HTMLElement) {
    return isHidden ? 0 : value(this);
  });
}

beforeEach(() => {
  isHidden = false;
  observers = [];
  vi.stubGlobal('ResizeObserver', FakeResizeObserver);
  const original = Element.prototype.getClientRects;
  vi.spyOn(Element.prototype, 'getClientRects').mockImplementation(function (this: Element) {
    return isHidden ? ([] as unknown as DOMRectList) : original.call(this);
  });
  const isFrame = (element: HTMLElement) => element.dataset.plCheck === 'overflow';
  measure('clientWidth', (element) => (isFrame(element) ? FRAME_WIDTH_PX : 1000));
  measure('scrollWidth', (element) =>
    element.parentElement !== null && isFrame(element.parentElement)
      ? (element.textContent ?? '').length * CHAR_WIDTH_PX
      : 0,
  );
});

afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

async function mountDocument(code: string): Promise<VueWrapper> {
  const result = validateDefinition(copy(labelDefinition));
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  const definition: FormDefinition = result.value;
  const mounted = mount(PaperloomDocument, {
    props: { definition, records: [{ values: { code } }] },
    attachTo: document.body,
  });
  await settle();
  return mounted;
}

/** 隠していた帳票を表示する。大きさが 0 から変わるので、ブラウザは ResizeObserver で知らせる。 */
async function show(): Promise<void> {
  isHidden = false;
  observers.forEach(({ notify }) => notify());
  await settle();
}

function renderedCodes(mounted: VueWrapper): string[][] {
  const events = mounted.emitted<[Issue[]]>('rendered') ?? [];
  return events.map(([issues]) => issues.map((issue) => issue.code));
}

describe('隠した状態で描いた帳票', () => {
  it('表示するまで描画の完了とせず、表示したら計り直して診断を通知する', async () => {
    isHidden = true;
    wrapper = await mountDocument(LONG_CODE);
    expect(wrapper.attributes('data-pl-ready')).toBe('false');
    expect(renderedCodes(wrapper)).toEqual([]);
    const generation = wrapper.attributes('data-pl-generation');

    await show();
    expect(wrapper.attributes('data-pl-ready')).toBe('true');
    expect(renderedCodes(wrapper)).toEqual([['render.text_overflow']]);
    // 文字の縮小（useShrinkToFit）は、入力の変わった回数が進むと計り直す。
    expect(wrapper.attributes('data-pl-generation')).not.toBe(generation);
  });

  it('隠している間に印字データを変えても、表示したときに1回だけ通知する', async () => {
    wrapper = await mountDocument('A');
    isHidden = true;
    await wrapper.setProps({ records: [{ values: { code: 'B' } }] });
    await settle();
    await wrapper.setProps({ records: [{ values: { code: LONG_CODE } }] });
    await settle();
    expect(wrapper.attributes('data-pl-ready')).toBe('false');
    expect(renderedCodes(wrapper)).toEqual([[]]);

    await show();
    expect(renderedCodes(wrapper)).toEqual([[], ['render.text_overflow']]);
  });

  it('表示しないまま外したら、見張りを終える', async () => {
    isHidden = true;
    wrapper = await mountDocument('A');
    expect(observers).toHaveLength(1);
    wrapper.unmount();
    wrapper = undefined;
    expect(observers).toHaveLength(0);
  });

  it('描画の完了を待ちきれなかったときは、隠れていることを理由として知らせる', async () => {
    isHidden = true;
    wrapper = await mountDocument('A');
    await expect(waitUntilReady(wrapper.element as HTMLElement, 0)).rejects.toThrow(
      '帳票が表示されていないため',
    );
  });
});
