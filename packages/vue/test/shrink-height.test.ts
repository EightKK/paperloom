import { afterEach, describe, expect, it } from 'vitest';
import type { VueWrapper } from '@vue/test-utils';
import type { TextComponent } from '@paperloom/core';
import { hasShrinkStrut, textBoxStyle } from '../src/layout/text-style.js';
import { copy, flowDefinition, renderForm } from './helpers.js';

/**
 * 高さを決めない fit: shrink の文字。枠の高さは縮める前の大きさの行の高さにし（Java の描画と同じ）、
 * 縮めた文字は verticalAlign でその枠の中に置く。高さが印字データの長さで変わらないようにするため。
 */

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

const shrink: TextComponent = { type: 'text', text: 'A', fontPt: 20, fit: 'shrink', widthMm: 60 };

describe('hasShrinkStrut', () => {
  it('高さを決めない shrink の文字だけが、縮める前の行の高さを枠の高さにする', () => {
    expect(hasShrinkStrut(shrink)).toBe(true);
    expect(hasShrinkStrut({ ...shrink, heightMm: 10 })).toBe(false);
    expect(hasShrinkStrut({ ...shrink, fit: 'wrapShrink' })).toBe(false);
    expect(hasShrinkStrut({ ...shrink, fit: undefined })).toBe(false);
    expect(hasShrinkStrut({ ...shrink, cells: { count: 4 } })).toBe(false);
  });
});

describe('textBoxStyle', () => {
  it('縦の揃えは、ふつうの枠では縦並びの主軸、高さを決めない shrink の枠では交差軸で決める', () => {
    expect(textBoxStyle({ ...shrink, heightMm: 10, verticalAlign: 'middle' })).toMatchObject({
      justifyContent: 'center',
    });
    const strut = textBoxStyle({ ...shrink, verticalAlign: 'bottom' });
    expect(strut).toMatchObject({ alignItems: 'flex-end' });
    expect(strut).not.toHaveProperty('justifyContent');
    expect(textBoxStyle(shrink)).toMatchObject({ alignItems: 'flex-start' });
  });
});

describe('高さを決めない shrink の文字の描画', () => {
  it('縮める前の大きさの見えない文字を、文字の後ろに重ねる', async () => {
    const definition = copy(flowDefinition) as Record<string, any>;
    definition.body.children[0] = { ...shrink, text: 'WWWWWWWWWWWWWWWWWWWWWWWW' };
    definition.body.children.push({ ...shrink, heightMm: 10 });
    wrapper = await renderForm(definition, { lists: { lines: [] } });

    const box = wrapper.find('[data-pl-path="/body/children/0"]');
    expect(box.classes()).toContain('pl-text--strut');
    const [content, strut] = Array.from(box.element.children) as HTMLElement[];
    // 診断は枠の最初の子を文字として計測するので、文字を先に置く。
    expect(content!.classList.contains('pl-text__content')).toBe(true);
    expect(strut!.classList.contains('pl-text__strut')).toBe(true);
    expect(strut!.getAttribute('aria-hidden')).toBe('true');
    expect(strut!.textContent).toBe('WWWWWWWWWWWWWWWWWWWWWWWW');
    expect(strut!.style.fontSize).toBe('20pt');

    const sized = wrapper.find('[data-pl-path="/body/children/3"]');
    expect(sized.classes()).not.toContain('pl-text--strut');
    expect(sized.find('.pl-text__strut').exists()).toBe(false);
  });
});
