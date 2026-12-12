import { afterEach, expect, it, vi } from 'vitest';
import { printDocument } from '../src/index.js';
import { renderForm, labelDefinition } from './helpers.js';

const mounted: Awaited<ReturnType<typeof renderForm>>[] = [];
async function label(widthMm = 70) {
  const wrapper = await renderForm(
    { ...labelDefinition, paper: { ...labelDefinition.paper, widthMm } },
    { values: { code: 'OLD' } },
  );
  mounted.push(wrapper);
  return wrapper;
}
afterEach(() => {
  for (const wrapper of mounted.splice(0)) wrapper.unmount();
  vi.unstubAllGlobals();
});

it('データ変更直後は新しい描画の完了まで待つ', async () => {
  const wrapper = await label();
  const print = vi.fn(() => {
    expect(wrapper.attributes('data-pl-ready')).toBe('true');
    expect(wrapper.text()).toContain('NEW');
    expect(wrapper.emitted('rendered')).toHaveLength(2);
  });
  vi.stubGlobal('print', print);
  void wrapper.setProps({ records: [{ values: { code: 'NEW' } }] });
  await printDocument();
  expect(print).toHaveBeenCalledOnce();
});

it('外れた帳票と待機中に変わった帳票は印刷しない', async () => {
  const print = vi.fn();
  vi.stubGlobal('print', print);
  const wrapper = await label();
  const root = wrapper.element as HTMLElement;
  await wrapper.setProps({ records: [{ values: { code: 'SECOND' } }] });
  const pending = printDocument(root);
  await Promise.resolve();
  await wrapper.setProps({ records: [{ values: { code: 'THIRD' } }] });
  await expect(pending).rejects.toThrow();
  mounted.pop()?.unmount();
  await expect(printDocument(root)).rejects.toThrow();
  expect(print).not.toHaveBeenCalled();
});

it('印刷対象の用紙を使い、印刷失敗後も用紙と排他状態を戻す', async () => {
  const first = (await label()).element as HTMLElement;
  await label(100);
  const style = () => document.querySelector('style[data-paperloom-page]')?.textContent;
  const print = vi.fn(() => {
    expect(style()).toContain('70mm');
    expect(first.hasAttribute('data-pl-print-target')).toBe(true);
    throw new Error('印刷失敗');
  });
  vi.stubGlobal('print', print);
  const pending = printDocument(first);
  await expect(printDocument(first)).rejects.toThrow('印刷中');
  await expect(pending).rejects.toThrow('印刷失敗');
  expect(style()).toContain('100mm');
  expect(first.hasAttribute('data-pl-print-target')).toBe(false);
  print.mockImplementation(() => {
    throw new Error('再試行');
  });
  await expect(printDocument(first)).rejects.toThrow('再試行');
});
