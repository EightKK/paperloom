import { afterEach, expect, it, vi } from 'vitest';
import { printDocument } from '../src/index.js';
import { renderForm, labelDefinition, settle } from './helpers.js';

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
    window.dispatchEvent(new Event('afterprint'));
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

it('同じ値の補正オブジェクトを渡し直しても描画を繰り返さない', async () => {
  const wrapper = await label();
  await wrapper.setProps({ printOffset: { xMm: 1, yMm: 0 } });
  await settle();
  const count = wrapper.emitted('rendered')?.length;
  await wrapper.setProps({ printOffset: { xMm: 1, yMm: 0 } });
  await settle();
  expect(wrapper.emitted('rendered')).toHaveLength(count!);
  await wrapper.setProps({ printOffset: { xMm: 1, yMm: 2 } });
  await settle();
  expect(wrapper.emitted('rendered')).toHaveLength(count! + 1);
});

it('非同期の印刷中は別の帳票を追加しても用紙と排他を保ち、afterprint で戻す', async () => {
  const first = (await label()).element as HTMLElement;
  const print = vi.fn();
  vi.stubGlobal('print', print);
  const pending = printDocument(first);
  await settle();
  expect(print).toHaveBeenCalledOnce();
  await label(100);
  const style = () => document.querySelector('style[data-paperloom-page]')?.textContent;
  expect(style()).toContain('70mm');
  expect(first.hasAttribute('data-pl-print-target')).toBe(true);
  await expect(printDocument(first)).rejects.toThrow('印刷中');
  window.dispatchEvent(new Event('afterprint'));
  await pending;
  expect(style()).toContain('100mm');
  expect(first.hasAttribute('data-pl-print-target')).toBe(false);
});

it('Shadow DOM 内の帳票は接続中だけ印刷できる', async () => {
  const first = (await label()).element as HTMLElement;
  const host = document.body.appendChild(document.createElement('div'));
  const shadow = host.attachShadow({ mode: 'closed' });
  shadow.append(first);
  const print = vi.fn(() => window.dispatchEvent(new Event('afterprint')));
  vi.stubGlobal('print', print);
  try {
    await printDocument(first);
  } finally {
    host.remove();
  }
  await expect(printDocument(first)).rejects.toThrow();
  expect(print).toHaveBeenCalledOnce();
});

it('終了通知がないときはタイムアウトして次の印刷を許可する', async () => {
  const root = (await label()).element as HTMLElement;
  vi.stubGlobal('print', vi.fn());
  vi.useFakeTimers();
  try {
    const rejected = expect(printDocument(root)).rejects.toThrow('終了を確認');
    await vi.advanceTimersByTimeAsync(300000);
    await rejected;
    expect(root.hasAttribute('data-pl-print-target')).toBe(false);
    vi.stubGlobal('print', () => window.dispatchEvent(new Event('afterprint')));
    await printDocument(root);
  } finally {
    vi.useRealTimers();
  }
});
