import { afterEach, describe, expect, it } from 'vitest';
import type { VueWrapper } from '@vue/test-utils';
import { copy, labelDefinition, renderForm } from './helpers.js';

/** moduleMm（1モジュールの幅）で描くバーコード。 */

let wrapper: VueWrapper | undefined;
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
});

function labelWith(barcode: Record<string, unknown>) {
  const definition = copy(labelDefinition) as Record<string, any>;
  Object.assign(definition.body.children[1], barcode);
  return definition;
}

describe('moduleMm', () => {
  it('1次元バーコードは、モジュールの数×moduleMm の幅で中央に置く（高さは枠に合わせる）', async () => {
    // TAG-001 の Code 128 は 112 モジュール。0.375mm で 42mm（枠は 50mm）。
    wrapper = await renderForm(labelWith({ moduleMm: 0.375 }), [{ values: { code: 'TAG-001' } }]);
    const style = (wrapper.find('.pl-barcode__image').element as HTMLElement).style;
    expect([style.width, style.alignSelf, style.height]).toEqual(['42mm', 'center', '']);
    expect(wrapper.emitted('rendered')?.at(-1)).toEqual([[]]);
  });

  it('2次元バーコードは、幅と高さをモジュールの数×moduleMm にする', async () => {
    // TAG-261204-017 の QR コードは 21×21。0.4mm で 8.4mm 角（枠は 50×10mm）。
    wrapper = await renderForm(labelWith({ symbology: 'qrcode', moduleMm: 0.4 }), [
      { values: { code: 'TAG-261204-017' } },
    ]);
    const style = (wrapper.find('.pl-barcode__image').element as HTMLElement).style;
    expect([style.width, style.height]).toEqual(['8.4mm', '8.4mm']);
  });

  it('枠に収まらないときは描かず、render.barcode_invalid で知らせる', async () => {
    wrapper = await renderForm(labelWith({ moduleMm: 0.5 }), [{ values: { code: 'TAG-001' } }]);
    expect(wrapper.find('.pl-barcode__image').exists()).toBe(false);
    const issues = wrapper.emitted('rendered')?.at(-1)?.[0] as { code: string; message: string }[];
    expect(issues.map((issue) => issue.code)).toEqual(['render.barcode_invalid']);
    expect(issues[0]?.message).toContain('必要な幅 56.0mm');
  });

  it('部品に id があれば、描画の診断にも添える', async () => {
    wrapper = await renderForm(labelWith({ id: 'tagCode', moduleMm: 0.5 }), [
      { values: { code: 'TAG-001' } },
    ]);
    expect(wrapper.emitted('rendered')?.at(-1)?.[0]).toMatchObject([
      { code: 'render.barcode_invalid', path: '/body/children/1', componentId: 'tagCode' },
    ]);
  });
});
