import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { mount, type VueWrapper } from '@vue/test-utils';
import {
  validateDefinition,
  validateRecords,
  type FormData,
  type FormDefinition,
  type Issue,
} from '@paperloom/core';
import { nextTick, reactive } from 'vue';
import { PaperloomDocument } from '../src/index.js';
import { copy, fixedRowsDefinition, labelDefinition, settle } from './helpers.js';

/**
 * reactive な印字データを、配列を差し替えずにその場で書き換えたときの描き直し。
 * 利用側のアプリが同じ配列を持ち続け、値や行だけを変えることがある（入力画面のプレビューなど）。
 *
 * happy-dom は文字を並べないので、はみ出しの計測を置き換える：はみ出しを確かめる枠（data-pl-check）の幅は
 * 100px、その中の文字の幅は1文字 10px。10文字を超える文字は枠からはみ出す。
 */

const FRAME_WIDTH_PX = 100;
const CHAR_WIDTH_PX = 10;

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

beforeEach(() => {
  const isFrame = (element: HTMLElement) => element.dataset.plCheck === 'overflow';
  const textWidth = (element: HTMLElement) =>
    element.parentElement !== null && isFrame(element.parentElement)
      ? (element.textContent ?? '').length * CHAR_WIDTH_PX
      : 0;
  measure('clientWidth', (element) => (isFrame(element) ? FRAME_WIDTH_PX : 1000));
  measure('clientHeight', () => 1000);
  measure('scrollWidth', textWidth);
  measure('offsetWidth', textWidth);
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
});

function definitionOf(input: unknown): FormDefinition {
  const result = validateDefinition(input);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return result.value;
}

/** 検証を通した印字データを、利用側のアプリと同じく reactive にして返す。 */
function reactiveRecords(definition: FormDefinition, data: unknown): FormData[] {
  const result = validateRecords(definition, data);
  if (!result.ok) throw new Error(JSON.stringify(result.issues));
  return reactive(result.value);
}

async function mountDocument(definition: FormDefinition, records: FormData[]) {
  const mounted = mount(PaperloomDocument, {
    props: { definition, records },
    attachTo: document.body,
  });
  await settle();
  return mounted;
}

function renderedCount(mounted: VueWrapper): number {
  return mounted.emitted('rendered')?.length ?? 0;
}

function lastIssues(mounted: VueWrapper): Pick<Issue, 'code' | 'path'>[] {
  const issues = mounted.emitted<[Issue[]]>('rendered')?.at(-1)?.[0] ?? [];
  return issues.map(({ code, path }) => ({ code, path }));
}

describe('印字データをその場で書き換えたときの描き直し', () => {
  it('値を書き換えると、完了の印を外して描き直し、はみ出しを通知し直す', async () => {
    const definition = definitionOf(labelDefinition);
    const records = reactiveRecords(definition, [{ values: { code: 'A' } }]);
    wrapper = await mountDocument(definition, records);
    const count = renderedCount(wrapper);
    expect(lastIssues(wrapper)).toEqual([]);

    records[0]!.values!.code = 'ABCDEFGHIJKLMNOPQRST';
    await nextTick();
    expect(wrapper.attributes('data-pl-ready')).toBe('false');
    await settle();
    expect(wrapper.attributes('data-pl-ready')).toBe('true');
    expect(renderedCount(wrapper)).toBe(count + 1);
    expect(lastIssues(wrapper)).toEqual([
      { code: 'render.text_overflow', path: '/body/children/0' },
    ]);
  });

  it('値を書き換えても、配列を差し替えても、描き直しの通知は変更ごとに1回', async () => {
    const definition = definitionOf(labelDefinition);
    const records = reactiveRecords(definition, [{ values: { code: 'A' } }]);
    wrapper = await mountDocument(definition, records);
    const count = renderedCount(wrapper);

    records[0]!.values!.code = 'B';
    await settle();
    expect(renderedCount(wrapper)).toBe(count + 1);

    // 同じ時点のいくつもの書き換えは、まとめて1回。
    records[0]!.values!.code = 'C';
    records[0]!.values!.quantity = 3;
    await settle();
    expect(renderedCount(wrapper)).toBe(count + 2);

    await wrapper.setProps({ records: reactiveRecords(definition, [{ values: { code: 'D' } }]) });
    await settle();
    expect(renderedCount(wrapper)).toBe(count + 3);
    expect(wrapper.find('[data-pl-path="/body/children/0"]').text()).toBe('D');
  });

  describe('固定行数の帳票の合計・繰越', () => {
    /** 1ページ5行。頁計（children/2）・繰越（children/3）・一覧の合計（children/4）を描く。 */
    function slipDefinition(): FormDefinition {
      const input = copy(fixedRowsDefinition) as Record<string, any>;
      input.body.children.push({
        type: 'text',
        field: '$list.lines.sum.amount',
        xMm: 100,
        yMm: 76,
        widthMm: 40,
        heightMm: 6,
      });
      return definitionOf(input);
    }

    function slipRecords(definition: FormDefinition, rowCount: number): FormData[] {
      const lines = Array.from({ length: rowCount }, (_, index) => ({
        name: `品目${index + 1}`,
        amount: 100,
      }));
      return reactiveRecords(definition, { lists: { lines } });
    }

    /** ページごとの [頁計, 繰越, 一覧の合計]。 */
    function totalsOf(mounted: VueWrapper): string[][] {
      return mounted
        .findAll('.pl-sheet')
        .map((sheet) =>
          [2, 3, 4].map((index) => sheet.find(`[data-pl-path="/body/children/${index}"]`).text()),
        );
    }

    it('行の値を書き換えると、頁計・繰越・一覧の合計を数え直して通知し直す', async () => {
      const definition = slipDefinition();
      const records = slipRecords(definition, 7);
      wrapper = await mountDocument(definition, records);
      const count = renderedCount(wrapper);
      expect(totalsOf(wrapper)).toEqual([
        ['500', '0', '700'],
        ['200', '500', '700'],
      ]);

      records[0]!.lists!.lines![0]!.amount = 1100;
      await settle();
      expect(totalsOf(wrapper)).toEqual([
        ['1500', '0', '1700'],
        ['200', '1500', '1700'],
      ]);
      expect(renderedCount(wrapper)).toBe(count + 1);
      expect(wrapper.attributes('data-pl-ready')).toBe('true');
    });

    it('行を足すと、ページを分け直して通知し直す', async () => {
      const definition = slipDefinition();
      const records = slipRecords(definition, 7);
      wrapper = await mountDocument(definition, records);
      const count = renderedCount(wrapper);

      records[0]!.lists!.lines!.push(
        ...Array.from({ length: 4 }, (_, index) => ({ name: `追加${index + 1}`, amount: 10 })),
      );
      await settle();
      // 11行：1ページ目は元の1〜5行、2ページ目は元の6・7行と足した3行、3ページ目は足した最後の1行。
      expect(totalsOf(wrapper)).toEqual([
        ['500', '0', '740'],
        ['230', '500', '740'],
        ['10', '730', '740'],
      ]);
      expect(renderedCount(wrapper)).toBe(count + 1);
    });
  });
});
