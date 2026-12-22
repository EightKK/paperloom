// @vitest-environment happy-dom
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getBlob } from '../src/api/http.js';
import ServerPdfPane from '../src/components/ServerPdfPane.vue';

/** サーバの PDF の表示。前の帳票の PDF を、選んだ帳票の PDF と取り違えて見せないことを確かめる。 */

vi.mock(import('../src/api/http.js'), async (importOriginal) => ({
  ...(await importOriginal()),
  getBlob: vi.fn(),
}));

let wrapper: VueWrapper;
let respond: (blob: Blob) => void = () => undefined;
/** 作ったまま、まだ手放していない blob の URL。 */
let live: string[] = [];

beforeEach(async () => {
  live = [];
  let created = 0;
  vi.spyOn(URL, 'createObjectURL').mockImplementation(() => {
    created += 1;
    live.push(`blob:${created}`);
    return `blob:${created}`;
  });
  vi.spyOn(URL, 'revokeObjectURL').mockImplementation((url) => {
    live = live.filter((entry) => entry !== url);
  });
  vi.mocked(getBlob).mockImplementation(() => new Promise((resolve) => (respond = resolve)));
  wrapper = mount(ServerPdfPane, { props: { url: '/a.pdf' } });
  respond(new Blob());
  await flushPromises();
});
afterEach(() => vi.restoreAllMocks());

describe('サーバの PDF の表示', () => {
  it('別の帳票に切り替えたら、届くまで前の PDF を出さず、作っていることを知らせる', async () => {
    expect(wrapper.find('iframe').attributes('src')).toBe('blob:1');
    await wrapper.setProps({ url: '/b.pdf' });
    expect(wrapper.find('iframe').exists()).toBe(false);
    expect(wrapper.text()).toContain('作っています');
    respond(new Blob());
    await flushPromises();
    expect(wrapper.find('iframe').attributes('src')).toBe('blob:2');
    expect(live).toEqual(['blob:2']);
  });

  it('読み込んでいるあいだに閉じても、届いた PDF の URL を残さない', async () => {
    await wrapper.setProps({ url: '/b.pdf' });
    wrapper.unmount();
    respond(new Blob());
    await flushPromises();
    expect(live).toEqual([]);
  });
});
