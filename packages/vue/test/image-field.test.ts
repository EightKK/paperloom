import { afterEach, describe, expect, it } from 'vitest';
import type { VueWrapper } from '@vue/test-utils';
import { copy, labelDefinition, renderForm } from './helpers.js';

/** 印字データの値で選ぶ画像（image の field）。 */

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

function photoDefinition() {
  const definition = copy(labelDefinition) as Record<string, any>;
  definition.inputs.values.photo = { type: 'string' };
  definition.body.children.push({
    type: 'image',
    field: 'photo',
    xMm: 50,
    yMm: 2,
    widthMm: 18,
    heightMm: 18,
    alt: '写真',
  });
  return definition;
}

describe('image の field', () => {
  it('印字データの値のパスを、アプリの resolveAsset で解決して描く', async () => {
    wrapper = await renderForm(
      photoDefinition(),
      [
        { values: { code: 'A', photo: 'photos/a.png' } },
        { values: { code: 'B', photo: 'photos/b.png' } },
      ],
      (path) => `/assets/${path}`,
    );
    const sources = wrapper.findAll('.pl-image__content').map((image) => image.attributes('src'));
    expect(sources).toEqual(['/assets/photos/a.png', '/assets/photos/b.png']);
  });

  it('値が空なら何も描かない（「画像なし」も出さない）', async () => {
    wrapper = await renderForm(
      photoDefinition(),
      [{ values: { code: 'A', photo: '' } }],
      (path) => path,
    );
    expect(wrapper.find('[data-pl-path="/body/children/3"]').exists()).toBe(true);
    expect(wrapper.find('.pl-image__content').exists()).toBe(false);
    expect(wrapper.find('.pl-placeholder').exists()).toBe(false);
  });
});
