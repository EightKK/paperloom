import { beforeEach, describe, expect, it, vi } from 'vitest';
import { getJson, postJson } from '../src/api/http.js';
import type { LabelSetup, ShipmentLabels, ShipmentSummary } from '../src/api/types.js';
import { useLabels } from '../src/labels/use-labels.js';

/**
 * 得意先ラベルの画面の状態。応答は始めた順に届くとは限らない。設定を変える操作の途中で別の出荷を選んでも、
 * 選んでいない出荷のラベルを表示・印刷しないこと、1つの読み込みの成功で他の読み込みの誤りを消さないこと、
 * 設定を変える操作を2回送らないことを確かめる。
 */

vi.mock(import('../src/api/http.js'), async (importOriginal) => ({
  ...(await importOriginal()),
  getJson: vi.fn(),
  postJson: vi.fn(),
}));

interface PendingRequest {
  readonly path: string;
  resolve(value: unknown): void;
  reject(reason: unknown): void;
}

let pending: PendingRequest[] = [];

function request(path: string): Promise<never> {
  return new Promise((resolve, reject) => {
    pending.push({ path, resolve: (value) => resolve(value as never), reject });
  });
}

/** path への要求のうち、まだ応えていない最初のものを取り出す。なければ失敗させる。 */
function take(path: string): PendingRequest {
  const index = pending.findIndex((entry) => entry.path === path);
  const found = pending[index];
  if (found === undefined) {
    throw new Error(
      `${path} への要求がありません（${pending.map((entry) => entry.path).join('、')}）`,
    );
  }
  pending.splice(index, 1);
  return found;
}

/** 待っている Promise の続きを、すべて進める。 */
function flush(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 0));
}

function labelsOf(shipmentNo: string): ShipmentLabels {
  return { shipmentNo, labels: [], groups: [], reads: {} };
}

const SETUP = { stage: 'CUSTOMER_E_ADDED' } as LabelSetup;
const SHIPMENTS = [{ shipmentNo: 'S-A' }, { shipmentNo: 'S-B' }] as ShipmentSummary[];

/** 出荷を選び、そのラベルの応答まで済ませる。 */
async function selectAndAnswer(store: ReturnType<typeof useLabels>, shipmentNo: string) {
  const loading = store.select(shipmentNo);
  take(`api/labels/shipments/${shipmentNo}`).resolve(labelsOf(shipmentNo));
  await loading;
}

beforeEach(() => {
  pending = [];
  vi.mocked(getJson).mockImplementation(request);
  vi.mocked(postJson).mockImplementation(request);
});

describe('設定を変えたあとの読み直し', () => {
  it('操作の応答を待つあいだに別の出荷を選んだら、選んだ出荷を読み直す', async () => {
    const store = useLabels();
    await selectAndAnswer(store, 'S-A');
    const change = store.changeSetup('customer-e');
    await selectAndAnswer(store, 'S-B');
    take('api/labels/setup/customer-e').resolve(SETUP);
    await flush();
    take('api/labels/shipments').resolve(SHIPMENTS);
    // 押したときの出荷（S-A）ではなく、今選んでいる出荷（S-B）を読み直す。
    take('api/labels/shipments/S-B').resolve(labelsOf('S-B'));
    await change;
    expect(store.labels.value?.shipmentNo).toBe('S-B');
    expect(pending).toEqual([]);
  });

  it('読み直しの応答を待つあいだに別の出荷を選んだら、前の出荷の応答で上書きしない', async () => {
    const store = useLabels();
    await selectAndAnswer(store, 'S-A');
    const change = store.changeSetup('customer-e');
    take('api/labels/setup/customer-e').resolve(SETUP);
    await flush();
    await selectAndAnswer(store, 'S-B');
    take('api/labels/shipments').resolve(SHIPMENTS);
    take('api/labels/shipments/S-A').resolve(labelsOf('S-A'));
    await change;
    expect(store.labels.value?.shipmentNo).toBe('S-B');
  });

  it('同じ出荷を読み直すあいだは前のラベルを出したまま、読み込み中と分かる', async () => {
    const store = useLabels();
    await selectAndAnswer(store, 'S-A');
    const change = store.changeSetup('customer-e');
    take('api/labels/setup/customer-e').resolve(SETUP);
    await flush();
    expect(store.labels.value?.shipmentNo).toBe('S-A');
    expect(store.isLoadingLabels.value).toBe(true);
    take('api/labels/shipments').resolve(SHIPMENTS);
    take('api/labels/shipments/S-A').resolve(labelsOf('S-A'));
    await change;
    expect(store.isLoadingLabels.value).toBe(false);
  });
});

describe('設定を変える操作', () => {
  it('応答が届くまで、次の操作を送らない', async () => {
    const store = useLabels();
    const first = store.changeSetup('customer-e');
    const second = store.changeSetup('customer-e');
    expect(store.isChanging.value).toBe(true);
    take('api/labels/setup/customer-e').resolve(SETUP);
    expect(pending.some((entry) => entry.path === 'api/labels/setup/customer-e')).toBe(false);
    await flush();
    take('api/labels/shipments').resolve(SHIPMENTS);
    await Promise.all([first, second]);
    expect(store.isChanging.value).toBe(false);
    expect(store.setup.value).toBe(SETUP);
  });

  it('操作が失敗したら理由を出し、次の操作を受け付ける', async () => {
    const store = useLabels();
    const change = store.changeSetup('broken');
    take('api/labels/setup/broken').reject(new Error('先に得意先 E のラベルを足してください'));
    await change;
    expect(store.errors.value).toEqual(['先に得意先 E のラベルを足してください']);
    expect(store.isChanging.value).toBe(false);
  });
});

describe('誤りの表示', () => {
  it('出荷の一覧を読めなかった誤りを、設定の読み込みの成功で消さない', async () => {
    const store = useLabels();
    const opening = store.open();
    take('api/labels/shipments').reject(new Error('出荷の一覧を読めません'));
    await flush();
    take('api/labels/setup').resolve(SETUP);
    await opening;
    expect(store.errors.value).toEqual(['出荷の一覧を読めません']);
  });

  it('設定を変えたあとの読み直しの誤りを、操作の成功で消さない', async () => {
    const store = useLabels();
    await selectAndAnswer(store, 'S-A');
    const change = store.changeSetup('customer-e');
    take('api/labels/setup/customer-e').resolve(SETUP);
    await flush();
    take('api/labels/shipments').reject(new Error('出荷の一覧を読めません'));
    take('api/labels/shipments/S-A').reject(new Error('出荷 S-A のラベルを作れません'));
    await change;
    expect(store.errors.value).toEqual(['出荷の一覧を読めません', '出荷 S-A のラベルを作れません']);
  });

  it('同じ読み込みが成功したら、その誤りを消す', async () => {
    const store = useLabels();
    const opening = store.open();
    take('api/labels/shipments').reject(new Error('出荷の一覧を読めません'));
    take('api/labels/setup').resolve(SETUP);
    await opening;
    const change = store.changeSetup('reset');
    take('api/labels/setup/reset').resolve(SETUP);
    await flush();
    take('api/labels/shipments').resolve(SHIPMENTS);
    await change;
    expect(store.errors.value).toEqual([]);
  });

  it('画面を開いたとき、出荷を選んでいなければ最初の出荷を選ぶ', async () => {
    const store = useLabels();
    const opening = store.open();
    take('api/labels/shipments').resolve(SHIPMENTS);
    take('api/labels/setup').resolve(SETUP);
    await flush();
    take('api/labels/shipments/S-A').resolve(labelsOf('S-A'));
    await opening;
    expect(store.selected.value).toBe('S-A');
    expect(store.labels.value?.shipmentNo).toBe('S-A');
  });
});
