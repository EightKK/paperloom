import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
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

describe('更新の知らせの受け取り', () => {
  /** テストから、つながった・切れたを知らせられる EventSource。 */
  class FakeEventSource extends EventTarget {
    static readonly CLOSED = 2;
    static opened: FakeEventSource[] = [];
    readyState = 0;
    constructor() {
      super();
      FakeEventSource.opened.push(this);
    }
    open(): void {
      this.readyState = 1;
      this.dispatchEvent(new Event('open'));
    }
    /** 切れた。ブラウザは、途中で切れただけなら自分でつなぎ直し（0）、200 以外の応答ならやめる（2）。 */
    fail(readyState: 0 | 2): void {
      this.readyState = readyState;
      this.dispatchEvent(new Event('error'));
    }
  }
  const last = (): FakeEventSource => FakeEventSource.opened.at(-1)!;

  beforeEach(() => {
    FakeEventSource.opened = [];
    vi.useFakeTimers();
    vi.stubGlobal('EventSource', FakeEventSource);
    vi.stubGlobal('document', { baseURI: 'http://localhost/' });
  });
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('ブラウザがつなぎ直しをやめたら、間を置いて作り直し、つながるまで続ける', async () => {
    const shopfloor = await load();
    shopfloor.connect();
    last().open();
    expect(shopfloor.connected.value).toBe(true);

    last().fail(2);
    expect(shopfloor.connected.value).toBe(false);
    expect(FakeEventSource.opened).toHaveLength(1);
    await vi.advanceTimersByTimeAsync(10_000);
    expect(FakeEventSource.opened).toHaveLength(2);
    last().fail(2);
    await vi.advanceTimersByTimeAsync(10_000);
    expect(FakeEventSource.opened).toHaveLength(3);
    last().open();
    expect(shopfloor.connected.value).toBe(true);
    await vi.advanceTimersByTimeAsync(60_000);
    expect(FakeEventSource.opened).toHaveLength(3);
  });

  it('ブラウザが自分でつなぎ直しているあいだは、作り直さない', async () => {
    const shopfloor = await load();
    shopfloor.connect();
    last().open();
    last().fail(0);
    await vi.advanceTimersByTimeAsync(60_000);
    expect(FakeEventSource.opened).toHaveLength(1);
  });

  it('つなぎ直したら、切れていた間の実績を取り直す（はじめの接続では取り直さない）', async () => {
    const shopfloor = await load();
    shopfloor.connect();
    last().open();
    expect(pending).toHaveLength(0);
    last().fail(0);
    last().open();
    expect(pending).toHaveLength(1);
  });
});
