// @vitest-environment happy-dom
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { getJson } from '../src/api/http.js';
import { parseRoute } from '../src/shopfloor/route.js';
import ShopfloorScreen from '../src/shopfloor/ShopfloorScreen.vue';

/** 製造現場の操作画面。製造指図を選び直したとき、前の指図の工程を持ち越さないことを確かめる。 */

vi.mock(import('../src/api/http.js'), async (importOriginal) => ({
  ...(await importOriginal()),
  getJson: vi.fn(),
}));

const order = (orderNo: string, seqs: number[]) => ({
  orderNo,
  itemCode: orderNo,
  itemName: orderNo,
  quantity: 1,
  unit: '個',
  lotNo: 'L1',
  dueDate: '2026-12-10',
  priority: '通常',
  status: 'RUNNING',
  completed: 0,
  total: seqs.length,
  current: { seq: seqs[0], name: '工程' },
  routing: seqs.map((seq) => ({ seq, name: '工程' })),
});

let wrapper: VueWrapper | undefined;
let requested: string[] = [];

beforeEach(() => {
  requested = [];
  vi.stubGlobal('EventSource', class extends EventTarget {});
  vi.mocked(getJson).mockImplementation(async (path) => {
    requested.push(path);
    if (path !== 'api/mes/state') throw new Error(`${path} はありません`);
    const orders = [order('MO-A', [10, 20, 30]), order('MO-B', [10, 15])];
    return { revision: 1, updatedAt: '2026-12-04T10:00', simulating: false, orders } as never;
  });
});
afterEach(() => {
  wrapper?.unmount();
  wrapper = undefined;
  vi.unstubAllGlobals();
});

it('選んだ指図にない工程は求めず、作業中の工程に合わせる', async () => {
  const route = parseRoute('?order=MO-A&doc=instruction&op=30');
  wrapper = mount(ShopfloorScreen, { props: { route }, attachTo: document.body });
  await flushPromises();
  expect(wrapper.find('select').element.selectedIndex).toBe(3);

  const card = wrapper.findAll('.order-card').find((entry) => entry.text().includes('MO-B'));
  await card?.trigger('click');
  await flushPromises();
  expect(wrapper.find('select').element.selectedIndex).toBe(0);
  expect(requested.filter((path) => path.includes('MO-B'))).toEqual([
    'api/mes/orders/MO-B/instruction?op=current',
  ]);
});
