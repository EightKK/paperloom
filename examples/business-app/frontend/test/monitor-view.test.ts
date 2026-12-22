// @vitest-environment happy-dom
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../src/api/http.js';
import MonitorView from '../src/shopfloor/MonitorView.vue';
import { parseRoute } from '../src/shopfloor/route.js';

/** モニタ表示。このタブから印刷したときに帳票だけが出ることを、画面だけの印（pl-screen-only）で確かめる。 */

vi.mock(import('../src/api/http.js'), async (importOriginal) => ({
  ...(await importOriginal()),
  getJson: vi.fn(),
}));

let wrapper: VueWrapper | undefined;

beforeEach(() => {
  vi.stubGlobal('EventSource', class extends EventTarget {});
  vi.mocked(getJson).mockRejectedValue(new Error('サーバに接続できません'));
});
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
  vi.unstubAllGlobals();
});

describe('モニタ表示', () => {
  it('エラーの文は画面だけに出し、印刷には出さない', async () => {
    const route = parseRoute('?view=monitor&order=MO-1');
    wrapper = mount(MonitorView, { props: { route } });
    await flushPromises();
    const alerts = wrapper.findAll('[role="alert"]');
    expect(alerts.map((alert) => alert.text())).toEqual(['サーバに接続できません']);
    expect(alerts.every((alert) => alert.classes('pl-screen-only'))).toBe(true);
  });
});
