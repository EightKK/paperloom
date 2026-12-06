import { describe, expect, it } from 'vitest';
import { mount } from '@vue/test-utils';
import { validateDefinition, type Issue, type TextComponent } from '@paperloom/core';
import { PaperloomDocument } from '../src/index.js';
import { rotatedContentStyle } from '../src/layout/placement-style.js';
import { textBoxStyle } from '../src/layout/text-style.js';
import { copy, labelDefinition, renderForm, settle } from './helpers.js';

/** 下地・透かし・部数（複写式）・縦書き・回転の描画。 */

describe('回転と縦書きのスタイル', () => {
  it('90度回す部品は、幅と高さを入れ替えて枠の中央で回す', () => {
    const text: TextComponent = {
      type: 'text',
      text: 'A',
      xMm: 0,
      yMm: 0,
      widthMm: 10,
      heightMm: 30,
      rotateDeg: 90,
    };
    expect(rotatedContentStyle(text, 90)).toEqual({
      position: 'absolute',
      left: '-10mm',
      top: '10mm',
      width: '30mm',
      height: '10mm',
      transform: 'rotate(90deg)',
    });
  });

  it('縦書きは枠ごと vertical-rl にする', () => {
    const text: TextComponent = { type: 'text', text: '縦', writingMode: 'vertical' };
    expect(textBoxStyle(text)).toMatchObject({
      writingMode: 'vertical-rl',
      textOrientation: 'mixed',
    });
    expect(textBoxStyle({ type: 'text', text: '横' })).not.toHaveProperty('writingMode');
  });
});

describe('下地・透かし・部数', () => {
  const definition = {
    ...copy(labelDefinition),
    background: { src: 'base.svg', print: false },
    watermark: { field: '$copy.label', when: { field: '$copy.id', equals: 'office' } },
    copies: [
      { id: 'customer', label: 'お客様用' },
      { id: 'office', label: '控' },
    ],
  };

  it('部ごとにページを描き、条件を満たす部にだけ透かしを描く', async () => {
    const wrapper = await renderForm(definition, { values: { code: 'A-1' } }, (path) => `/${path}`);
    const sheets = wrapper.findAll('.pl-sheet');
    expect(sheets).toHaveLength(2);
    expect(sheets[0]?.find('.pl-watermark').exists()).toBe(false);
    expect(sheets[1]?.find('.pl-watermark__text').text()).toBe('控');
    wrapper.unmount();
  });

  it('印刷しない下地には印の class を付ける', async () => {
    const wrapper = await renderForm(definition, { values: { code: 'A-1' } }, (path) => `/${path}`);
    const background = wrapper.find('.pl-sheet__background');
    expect(background.classes()).toContain('pl-sheet__background--screen-only');
    expect(background.find('img').attributes('src')).toBe('/base.svg');
    wrapper.unmount();
  });

  it('回す部品は外側の枠の中で描く', async () => {
    const rotated = copy(labelDefinition) as Record<string, any>;
    rotated.body.children[0].rotateDeg = 270;
    const wrapper = await renderForm(rotated, { values: { code: 'A-1' } });
    const outer = wrapper.find('.pl-rotated');
    expect(outer.attributes('style')).toContain('width: 40mm');
    expect(outer.find('.pl-rotated__content').attributes('style')).toContain('rotate(270deg)');
    expect(outer.find('.pl-text').text()).toBe('A-1');
    wrapper.unmount();
  });
});

describe('下地の画像を読み込めないとき', () => {
  const definition = { ...copy(labelDefinition), background: { src: 'base.png' } };

  function lastIssues(wrapper: { emitted: <T>(name: string) => T[] | undefined }) {
    const issues = wrapper.emitted<[Issue[]]>('rendered')?.at(-1)?.[0] ?? [];
    return issues.map(({ code, path }) => `${code} ${path}`);
  }

  it('参照先を解決できなければ render.asset_missing を知らせる', async () => {
    const wrapper = await renderForm(definition, { values: { code: 'A-1' } });
    expect(lastIssues(wrapper)).toEqual(['render.asset_missing /background']);
    wrapper.unmount();
  });

  it('画像の読み込みに失敗したら、画像の部品と同じく render.asset_missing を知らせる', async () => {
    const validated = validateDefinition(definition);
    if (!validated.ok) throw new Error('定義が正しくありません');
    const wrapper = mount(PaperloomDocument, {
      props: {
        definition: validated.value,
        records: [{ values: { code: 'A-1' } }],
        resolveAsset: (path: string) => `/missing/${path}`,
      },
      attachTo: document.body,
    });
    await wrapper.find('.pl-sheet__background img').trigger('error');
    await settle();
    expect(wrapper.find('.pl-sheet__background img').exists()).toBe(false);
    expect(lastIssues(wrapper)).toEqual(['render.asset_missing /background']);
    wrapper.unmount();
  });
});
