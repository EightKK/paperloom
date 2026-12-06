import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { VueWrapper } from '@vue/test-utils';
import { copy, labelDefinition, renderForm } from './helpers.js';

/**
 * fit: wrapShrink（折り返しても収まらないときに縮小する）。happy-dom は文字を並べないので、
 * 文字の高さを「文字の大きさ（pt）× 2 px」、枠の高さを 18px として計測を置き換える（許容 1px なので 9.5pt まで収まる）。
 */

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
  const isContent = (element: HTMLElement) => element.classList.contains('pl-text__content');
  const contentHeight = (element: HTMLElement) => Number.parseFloat(element.style.fontSize) * 2;
  measure('clientWidth', () => 200);
  measure('clientHeight', () => 18);
  measure('scrollWidth', () => 100);
  measure('offsetHeight', (element) => (isContent(element) ? contentHeight(element) : 18));
  measure('scrollHeight', (element) => (isContent(element) ? contentHeight(element) : 18));
});

afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
  for (const [name, descriptor] of originals) {
    if (descriptor === undefined) Reflect.deleteProperty(HTMLElement.prototype, name);
    else Object.defineProperty(HTMLElement.prototype, name, descriptor);
  }
  originals.clear();
});

function labelWithFit(fit: string) {
  const definition = copy(labelDefinition) as Record<string, any>;
  Object.assign(definition.body.children[0], { fit, fontPt: 12, minFontPt: 6 });
  return definition;
}

describe('fit: wrapShrink', () => {
  it('折り返した文字が枠より高いと、収まる大きさまで縮める', async () => {
    wrapper = await renderForm(labelWithFit('wrapShrink'), [{ values: { code: 'A' } }]);
    const content = wrapper.find('.pl-text__content').element as HTMLElement;
    expect(content.style.fontSize).toBe('9.5pt'); // 19px は、計測の許容（1px）の内側
    expect(wrapper.find('.pl-text').classes()).toContain('pl-text--wrapShrink');
  });

  it('wrap は縮めない', async () => {
    wrapper = await renderForm(labelWithFit('wrap'), [{ values: { code: 'A' } }]);
    const content = wrapper.find('.pl-text__content').element as HTMLElement;
    expect(content.style.fontSize).toBe('12pt');
  });
});
