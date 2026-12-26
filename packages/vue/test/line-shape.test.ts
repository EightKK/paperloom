import { afterEach, expect, it } from 'vitest';
import type { VueWrapper } from '@vue/test-utils';
import { copy, flowDefinition, renderForm } from './helpers.js';

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

/**
 * Chrome は SVG の領域の高さを 1/64px 単位に切り捨てる。縦横比を保つと、0.2mm の横線では幅も約 0.8%
 * （186mm の線で約 1.5mm）縮むので、縦と横を別々に合わせる。
 */
it('細い線の SVG は縦横比を保たず、指定した長さのまま描く', async () => {
  const definition = copy(flowDefinition) as Record<string, any>;
  definition.body.children.push({
    type: 'box',
    heightMm: 5,
    children: [{ type: 'line', xMm: 0, yMm: 2, toXMm: 186, toYMm: 2, thicknessMm: 0.2 }],
  });
  wrapper = await renderForm(definition, [{ values: { title: '一覧' }, lists: { lines: [] } }]);
  expect(wrapper.get('svg.pl-shape').attributes('preserveAspectRatio')).toBe('none');
});
