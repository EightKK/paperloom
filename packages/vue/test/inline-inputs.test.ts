import { mount, type VueWrapper } from '@vue/test-utils';
import type { FormData, Issue } from '@paperloom/core';
import { afterEach, describe, expect, it } from 'vitest';
import { h, nextTick, ref, shallowRef } from 'vue';
import { PaperloomDocument } from '../src/index.js';
import { copy, labelDefinition, settle } from './helpers.js';

/**
 * 配列や関数をテンプレートに直接書いた親では、親が描き直すたびに参照が変わる。
 * rendered の結果を親の状態に入れると「通知 → 親の描き直し → 新しい参照」となるので、
 * 中身が同じなら描き直しと通知を繰り返さないことを確かめる。
 */

const definition = { ...labelDefinition } as any;
const imageDefinition = copy(labelDefinition) as any;
imageDefinition.background = { src: 'images/logo.png' };

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

/** rendered のたびに自分の状態を変えて描き直す親。propsOf は親が描くたびに呼ぶ。 */
async function mountParent(propsOf: (renderedCount: number) => Record<string, unknown>) {
  const count = ref(0);
  const Parent = () =>
    h('div', [
      h('output', count.value),
      h(PaperloomDocument, {
        definition,
        records: [],
        ...propsOf(count.value),
        onRendered: () => count.value++,
      }),
    ]);
  wrapper = mount(Parent, { attachTo: document.body });
  for (let step = 0; step < 6; step++) await settle();
  return { count, document: wrapper.find('.pl-document') };
}

describe('テンプレートに直接書いた値', () => {
  it('印字データの配列を毎回作っても、中身が同じなら描き直しは1回で止まる', async () => {
    const { count, document } = await mountParent(() => ({ records: [{ values: { code: 'A' } }] }));
    expect(count.value).toBe(1);
    expect(document.attributes('data-pl-ready')).toBe('true');
  });

  it('画像を解決する関数を毎回作っても、URL が同じなら描き直しは1回で止まる', async () => {
    const { count, document } = await mountParent(() => ({
      definition: imageDefinition,
      records: [{ values: { code: 'A' } }],
      resolveAsset: (path: string) => `/assets/${path}`,
    }));
    expect(count.value).toBe(1);
    expect(document.attributes('data-pl-ready')).toBe('true');
  });

  it('通知を受けた親が中身を変えたら、描き直して通知し直す', async () => {
    const { count, document } = await mountParent((rendered) => ({
      records: [{ values: { code: rendered === 0 ? 'A' : 'B' } }],
    }));
    expect(count.value).toBe(2);
    expect(document.text()).toContain('B');
  });

  it('通知を受けた親が画像の URL を変えたら、描き直して通知し直す', async () => {
    const { count, document } = await mountParent((rendered) => ({
      definition: imageDefinition,
      records: [{ values: { code: 'A' } }],
      resolveAsset: (path: string) => `/${rendered === 0 ? 'old' : 'new'}/${path}`,
    }));
    expect(count.value).toBe(2);
    expect(document.find('.pl-sheet__background img').attributes('src')).toBe(
      '/new/images/logo.png',
    );
  });

  it('通知と関係なく差し替えた印字データは、中身が同じでも通知する', async () => {
    // 読み込みごとに描画の完了を待つ画面（読み直した結果が前と同じこともある）を、待たせたままにしないため。
    const records = shallowRef<FormData[]>([{ values: { code: 'A' } }]);
    const received: Issue[][] = [];
    const Parent = () =>
      h(PaperloomDocument, {
        definition,
        records: records.value,
        onRendered: (issues: Issue[]) => received.push(issues),
      });
    wrapper = mount(Parent, { attachTo: document.body });
    await settle();
    expect(received).toHaveLength(1);
    records.value = [{ values: { code: 'A' } }];
    await nextTick();
    await settle();
    expect(received).toHaveLength(2);
  });
});
