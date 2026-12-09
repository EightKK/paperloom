import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { mount, type VueWrapper } from '@vue/test-utils';
import {
  validateDefinition,
  type FormData,
  type FormDefinition,
  type Issue,
} from '@paperloom/core';
import { reactive } from 'vue';
import { PaperloomDocument } from '../src/index.js';
import { copy, fixedRowsDefinition, labelDefinition, settle } from './helpers.js';

/**
 * fit: shrink の計算し直し。happy-dom は文字を並べないので、計測を置き換える。
 * - 枠の幅：要素のスタイルの width（mm）を px にした値 × boxScale（row の隣の部品などで枠が変わることの代わり）
 * - 文字の幅：文字の大きさ（px）× 文字数 × charWidthEm（書体の文字幅の代わり。テストの途中で変える）
 */

const PX_PER_MM = 96 / 25.4;
const PX_PER_PT = 96 / 72;

let charWidthEm = 1;
let boxScale = 1;
let wrapper: VueWrapper | undefined;
const originals = new Map<string, PropertyDescriptor | undefined>();

function measure(name: string, value: (element: HTMLElement) => number): void {
  originals.set(name, Object.getOwnPropertyDescriptor(HTMLElement.prototype, name));
  Object.defineProperty(HTMLElement.prototype, name, {
    configurable: true,
    get(this: HTMLElement) {
      return value(this);
    },
  });
}

/** document.fonts の代わり。ready は差し替えられる（読み込み中の書体を表す）。 */
let fontsReady: Promise<unknown> = Promise.resolve();
const fontsDescriptor = Object.getOwnPropertyDescriptor(document, 'fonts');

beforeEach(() => {
  charWidthEm = 1;
  boxScale = 1;
  fontsReady = Promise.resolve();
  Object.defineProperty(document, 'fonts', {
    configurable: true,
    value: {
      get ready() {
        return fontsReady;
      },
      *[Symbol.iterator]() {},
    },
  });
  // 文字の部品（pl-text）と、固定行数の表のセル（pl-cell）を同じように計る。
  const isText = (element: HTMLElement) =>
    element.classList.contains('pl-text') || element.classList.contains('pl-cell');
  const isContent = (element: HTMLElement) =>
    element.classList.contains('pl-text__content') ||
    element.classList.contains('pl-cell__content');
  const contentWidth = (element: HTMLElement) =>
    Number.parseFloat(element.style.fontSize) *
    PX_PER_PT *
    (element.textContent ?? '').length *
    charWidthEm;
  measure('clientWidth', (element) =>
    isText(element) ? Number.parseFloat(element.style.width) * PX_PER_MM * boxScale : 1000,
  );
  measure('clientHeight', () => 1000);
  measure('scrollWidth', (element) => (isContent(element) ? contentWidth(element) : 0));
  measure('offsetWidth', (element) => (isContent(element) ? contentWidth(element) : 0));
  measure('scrollHeight', () => 10);
  measure('offsetHeight', () => 10);
});

afterEach(async () => {
  wrapper?.unmount();
  wrapper = undefined;
  await settle();
  for (const [name, descriptor] of originals) {
    if (descriptor === undefined) Reflect.deleteProperty(HTMLElement.prototype, name);
    else Object.defineProperty(HTMLElement.prototype, name, descriptor);
  }
  originals.clear();
  if (fontsDescriptor === undefined) Reflect.deleteProperty(document, 'fonts');
  else Object.defineProperty(document, 'fonts', fontsDescriptor);
});

/** 10文字のコードを、幅 widthMm・10pt（下限 4pt）の shrink の文字に描く帳票定義。 */
function shrinkLabel(widthMm: number): FormDefinition {
  const input = copy(labelDefinition) as Record<string, any>;
  Object.assign(input.body.children[0], { fit: 'shrink', widthMm, fontPt: 10, minFontPt: 4 });
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

const records = [{ values: { code: 'ABCDEFGHIJ' } }];

async function mountShrinkLabel(widthMm: number): Promise<VueWrapper> {
  const mounted = mount(PaperloomDocument, {
    props: { definition: shrinkLabel(widthMm), records },
    attachTo: document.body,
  });
  await settle();
  return mounted;
}

function fontSizeOf(mounted: VueWrapper): string {
  return (mounted.find('.pl-text__content').element as HTMLElement).style.fontSize;
}

function lastIssues(mounted: VueWrapper): Issue[] {
  return mounted.emitted<[Issue[]]>('rendered')?.at(-1)?.[0] ?? [];
}

describe('fit: shrink の計算し直し', () => {
  it('文字が同じでも、枠の幅が変わったら計算し直す', async () => {
    wrapper = await mountShrinkLabel(40);
    expect(fontSizeOf(wrapper)).toBe('10pt');

    await wrapper.setProps({ definition: shrinkLabel(20) });
    await settle();
    // 20mm（約 75.6px）に10文字：5.5pt で約 73.3px。5.75pt（約 76.7px）は許容（1px）を超える。
    expect(fontSizeOf(wrapper)).toBe('5.5pt');
    expect(lastIssues(wrapper)).toEqual([]);
  });

  it('帳票全体の書体（fontFamily）が変わったら計算し直す', async () => {
    wrapper = await mountShrinkLabel(20);
    expect(fontSizeOf(wrapper)).toBe('5.5pt');

    // 文字幅が半分の書体に変える。
    charWidthEm = 0.5;
    await wrapper.setProps({ fontFamily: 'Narrow' });
    await settle();
    expect(fontSizeOf(wrapper)).toBe('10pt');
  });

  it('印字データが変わって枠の幅が変わったら、この部品の文字が同じでも計算し直す', async () => {
    wrapper = await mountShrinkLabel(40);
    expect(fontSizeOf(wrapper)).toBe('10pt');

    // ほかの部品の値で、この文字の枠が半分（20mm 相当）になった。
    boxScale = 0.5;
    await wrapper.setProps({ records: [{ values: { code: 'ABCDEFGHIJ', quantity: 1 } }] });
    await settle();
    expect(fontSizeOf(wrapper)).toBe('5.5pt');
  });

  it('印字データをその場で書き換えて枠の幅が変わったら、この部品の文字が同じでも計算し直す', async () => {
    const inPlace: FormData[] = reactive([{ values: { code: 'ABCDEFGHIJ' } }]);
    wrapper = mount(PaperloomDocument, {
      props: { definition: shrinkLabel(40), records: inPlace },
      attachTo: document.body,
    });
    await settle();
    expect(fontSizeOf(wrapper)).toBe('10pt');

    // 配列は同じまま、ほかの部品の値を書き換えて、この文字の枠が半分（20mm 相当）になった。
    boxScale = 0.5;
    inPlace[0]!.values!.quantity = 1;
    await settle();
    expect(fontSizeOf(wrapper)).toBe('5.5pt');
  });

  it('計算し直したあとも、書体の読み込みを待ってもう一度計算する', async () => {
    wrapper = await mountShrinkLabel(40);
    let finishLoading!: () => void;
    fontsReady = new Promise<void>((resolve) => (finishLoading = resolve));

    await wrapper.setProps({ definition: shrinkLabel(20) });
    await settle();
    expect(fontSizeOf(wrapper)).toBe('5.5pt');

    // 新しい文字の範囲の書体が読み込まれ、文字幅が変わった。
    charWidthEm = 0.5;
    finishLoading();
    await settle();
    expect(fontSizeOf(wrapper)).toBe('10pt');
  });

  it('書体の読み込みを待っているあいだに外しても、例外にならない', async () => {
    let finishLoading!: () => void;
    fontsReady = new Promise<void>((resolve) => (finishLoading = resolve));
    const rejections: unknown[] = [];
    const onRejection = (reason: unknown) => void rejections.push(reason);
    process.on('unhandledRejection', onRejection);
    try {
      const mounted = mount(PaperloomDocument, {
        props: { definition: shrinkLabel(20), records },
        attachTo: document.body,
      });
      await settle();
      mounted.unmount();
      finishLoading();
      await settle();
      // unhandledRejection は次のタスクで通知されるので、1回待つ。
      await new Promise((resolve) => setTimeout(resolve, 0));
    } finally {
      process.off('unhandledRejection', onRejection);
    }
    expect(rejections).toEqual([]);
  });
});

describe('固定行数の表のセルの縮小の計算し直し', () => {
  function slip(widthMm: number): FormDefinition {
    const input = copy(fixedRowsDefinition) as Record<string, any>;
    input.body.children[1].fontPt = 10;
    input.body.children[1].columns[0].widthMm = widthMm;
    const result = validateDefinition(input);
    if (!result.ok) throw new Error(JSON.stringify(result.issues));
    return result.value;
  }

  it('文字が同じでも、列の幅が変わったら計算し直す', async () => {
    const lines = { lists: { lines: [{ name: 'ABCDEFGHIJ', amount: 1 }] } };
    wrapper = mount(PaperloomDocument, {
      props: { definition: slip(40), records: [lines] },
      attachTo: document.body,
    });
    await settle();
    const cellFontSize = () =>
      (
        wrapper!.findAll('.pl-cell__content').find((cell) => cell.text() === 'ABCDEFGHIJ')!
          .element as HTMLElement
      ).style.fontSize;
    expect(cellFontSize()).toBe('10pt');

    await wrapper.setProps({ definition: slip(20) });
    await settle();
    expect(cellFontSize()).toBe('5.5pt');
  });
});
