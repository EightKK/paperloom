import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getJson, postJson } from '../src/api/http.js';
import type { MesState } from '../src/api/types.js';

/**
 * 製造現場の状態の取り直しと操作。応答は始めた順に届くとは限らない（更新の知らせが続けて届いたときなど）。
 * 先に始めた要求の古い応答が後から届いても、画面を古い実績に戻さないことを確かめる。
 */

vi.mock(import('../src/api/http.js'), async (importOriginal) => ({
  ...(await importOriginal()),
  getJson: vi.fn(),
  postJson: vi.fn(),
}));

interface Pending {
  resolve(state: MesState): void;
  reject(reason: unknown): void;
}

let pending: Pending[] = [];

function request(): Promise<never> {
  return new Promise((resolve, reject) => {
    pending.push({ resolve: (state) => resolve(state as never), reject });
  });
}

function stateAt(revision: number, updatedAt: string): MesState {
  return { revision, updatedAt } as MesState;
}

/** 待っている Promise の続きを、すべて進める。 */
function flush(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 0));
}

/** 状態はモジュールが持つので、テストごとに読み込み直す。 */
async function load() {
  vi.resetModules();
  const { useShopfloor } = await import('../src/shopfloor/use-shopfloor.js');
  return useShopfloor();
}

beforeEach(() => {
  pending = [];
  vi.mocked(getJson).mockImplementation(request);
  vi.mocked(postJson).mockImplementation(request);
});

describe('製造現場の状態', () => {
  it('後から始めた取り直しが先に返っても、先に始めた取り直しの古い応答で戻さない', async () => {
    const shopfloor = await load();
    const first = shopfloor.refresh();
    const second = shopfloor.refresh();
    pending[1]?.resolve(stateAt(2, '08:50'));
    await second;
    pending[0]?.resolve(stateAt(1, '08:30'));
    await first;
    expect(shopfloor.state.value?.updatedAt).toBe('08:50');
  });

  it('操作の応答の後に、それより前に始めた取り直しの応答が届いても戻さない', async () => {
    const shopfloor = await load();
    const refresh = shopfloor.refresh();
    const advance = shopfloor.advance('MO-1');
    pending[1]?.resolve(stateAt(3, '09:10'));
    await advance;
    pending[0]?.resolve(stateAt(2, '08:50'));
    await refresh;
    expect(shopfloor.state.value?.updatedAt).toBe('09:10');
  });

  it('先に始めた要求の失敗が後から届いても、新しい結果に誤りを出さない', async () => {
    const shopfloor = await load();
    const first = shopfloor.refresh();
    const second = shopfloor.refresh();
    pending[1]?.resolve(stateAt(2, '08:50'));
    await second;
    pending[0]?.reject(new Error('サーバに接続できません'));
    await first;
    expect(shopfloor.error.value).toBe('');
    expect(shopfloor.state.value?.updatedAt).toBe('08:50');
  });

  it('応答が始めた順に届けば、新しい結果で描き直す', async () => {
    const shopfloor = await load();
    const first = shopfloor.refresh();
    pending[0]?.resolve(stateAt(1, '08:30'));
    await first;
    const second = shopfloor.refresh();
    await flush();
    pending[1]?.resolve(stateAt(2, '08:50'));
    await second;
    expect(shopfloor.state.value?.updatedAt).toBe('08:50');
  });
});
