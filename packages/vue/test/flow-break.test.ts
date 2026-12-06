import { afterEach, describe, expect, it } from 'vitest';
import type { VueWrapper } from '@vue/test-utils';
import type { Component } from '@paperloom/core';
import { keepsTogetherInFlow } from '../src/layout/flow-break.js';
import { copy, flowDefinition, renderForm } from './helpers.js';

/**
 * flow の帳票の改ページ。Java の描画（FlowLayout）と同じく、高さを決めない stack・table・spacer だけを
 * 途中で分け、それ以外の部品は途中で分けずに次のページへ送る。
 */

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

const KEEP_TOGETHER = 'pl-keep-together';
const CHILD_PATH = '/body/children/0';

describe('keepsTogetherInFlow', () => {
  const text: Component = { type: 'text', text: 'A' };

  it('文字・box・row・画像・バーコード・区切り線は途中で分けない', () => {
    const components: Component[] = [
      text,
      { type: 'box', heightMm: 10, children: [] },
      { type: 'row', children: [text] },
      { type: 'image', src: 'logo.png', widthMm: 10, heightMm: 10 },
      { type: 'barcode', symbology: 'code128', text: 'A', widthMm: 30, heightMm: 10 },
      { type: 'rule' },
    ];
    expect(
      components.map((component) => keepsTogetherInFlow(component, 'stack', CHILD_PATH)),
    ).toEqual(components.map(() => true));
  });

  it('高さを決めた stack は途中で分けず、高さを決めない stack は中を流し込む', () => {
    const fixed: Component = { type: 'stack', heightMm: 30, children: [text] };
    expect(keepsTogetherInFlow(fixed, 'stack', CHILD_PATH)).toBe(true);
    expect(keepsTogetherInFlow({ type: 'stack', children: [text] }, 'stack', CHILD_PATH)).toBe(
      false,
    );
  });

  it('表と空白は途中で改ページできる', () => {
    const table: Component = {
      type: 'table',
      source: 'lines',
      columns: [{ header: 'A', field: 'a', weight: 1 }],
    };
    expect(keepsTogetherInFlow(table, 'stack', CHILD_PATH)).toBe(false);
    expect(keepsTogetherInFlow({ type: 'spacer', heightMm: 10 }, 'stack', CHILD_PATH)).toBe(false);
  });

  it('body の stack は高さを決めていても中を流し込み、body のほかの部品は途中で分けない', () => {
    expect(
      keepsTogetherInFlow({ type: 'stack', heightMm: 30, children: [text] }, 'stack', '/body'),
    ).toBe(false);
    expect(keepsTogetherInFlow({ type: 'box', heightMm: 10, children: [] }, 'stack', '/body')).toBe(
      true,
    );
  });

  it('row・box の子は親ごと送られるので対象にしない', () => {
    expect(keepsTogetherInFlow(text, 'row', '/body/children/0/children/0')).toBe(false);
    expect(keepsTogetherInFlow(text, 'box', '/body/children/0/children/0')).toBe(false);
  });
});

describe('flow の帳票の部品に付ける印', () => {
  it('途中で分けない部品の要素にだけ印を付ける', async () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.body.children.push(
      { type: 'spacer', heightMm: 5 },
      { type: 'stack', children: [{ type: 'text', text: 'A' }] },
      { type: 'stack', heightMm: 20, children: [{ type: 'text', text: 'B' }] },
      { type: 'text', text: 'C', widthMm: 20, heightMm: 10, rotateDeg: 90 },
    );
    wrapper = await renderForm(definition, {
      values: { title: '一覧' },
      lists: { lines: [{ name: 'A', amount: 1 }] },
    });
    const keeps = (path: string) =>
      wrapper!.find(`[data-pl-path="${path}"]`).classes().includes(KEEP_TOGETHER);
    expect(keeps('/body')).toBe(false);
    expect(keeps('/body/children/0')).toBe(true); // text
    expect(keeps('/body/children/1')).toBe(false); // table
    expect(keeps('/body/children/2')).toBe(true); // text
    expect(keeps('/body/children/3')).toBe(false); // spacer
    expect(keeps('/body/children/4')).toBe(false); // stack（高さなし）
    expect(keeps('/body/children/4/children/0')).toBe(true); // 流し込む stack の中の text
    expect(keeps('/body/children/5')).toBe(true); // stack（高さあり）
    // 回す部品は、用紙の上の枠（外側の要素）に印を付ける。
    const rotated = wrapper
      .find('[data-pl-path="/body/children/6"]')
      .element.closest('.pl-rotated');
    expect(rotated?.classList.contains(KEEP_TOGETHER)).toBe(true);
  });
});
