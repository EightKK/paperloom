import type { FormDefinition } from '@paperloom/core';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { effectScope, nextTick, ref, type EffectScope } from 'vue';
import { getJson } from '../src/api/http.js';
import type { DocumentData } from '../src/api/types.js';
import type { DocumentKind, OperationChoice } from '../src/shopfloor/route.js';
import { useDocument } from '../src/shopfloor/use-document.js';

/**
 * 製造現場の帳票（工程管理票・作業指示書）を、指図や帳票を変えながら読み込む。
 * 前の帳票が、新しい帳票の代わりに表示・印刷されないことを確かめる。
 */

vi.mock(import('../src/api/http.js'), async (importOriginal) => ({
  ...(await importOriginal()),
  getJson: vi.fn(),
}));
// forms-source は読み込むときに document を使うので、node で動かすこのテストでは置き換える。
vi.mock(import('../src/forms-source.js'), () => ({
  loadDefinitionFile: async (file: string) => ({ id: file, title: file }) as any as FormDefinition,
  checkRecords: (_definition: FormDefinition, records: readonly any[]) => ({ records, issues: [] }),
}));

interface PendingRequest {
  readonly path: string;
  resolve(data: DocumentData): void;
  reject(reason: unknown): void;
}

let pending: PendingRequest[] = [];
let scope: EffectScope;

beforeEach(() => {
  pending = [];
  scope = effectScope();
  vi.mocked(getJson).mockImplementation(
    (path) =>
      new Promise((resolve, reject) => {
        pending.push({ path, resolve: (data) => resolve(data as never), reject });
      }),
  );
});

afterEach(() => scope.stop());

/** 待っている Promise の続きを、すべて進める。 */
function flush(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 0));
}

function documentOf(orderNo: string, revision = 1): DocumentData {
  return {
    formId: 'traveler',
    version: 1,
    title: `${orderNo} 第${revision}版`,
    definitionFile: 'traveler.json',
    records: [{ values: { orderNo } }],
    operation: null,
  };
}

/** path への最後の問い合わせに、応答を返す。 */
async function respond(path: string, data: DocumentData): Promise<void> {
  const request = pending.findLast((entry) => entry.path === path);
  if (request === undefined) throw new Error(`${path} への問い合わせがありません`);
  request.resolve(data);
  await flush();
}

async function fail(path: string, message: string): Promise<void> {
  pending.findLast((entry) => entry.path === path)?.reject(new Error(message));
  await flush();
}

function setup(orderNo: string) {
  const refs = {
    orderNo: ref<string | undefined>(orderNo),
    doc: ref<DocumentKind>('traveler'),
    op: ref<OperationChoice>('current'),
    revision: ref<number | undefined>(1),
  };
  const sheet = scope.run(() => useDocument(refs.orderNo, refs.doc, refs.op, refs.revision))!;
  return { ...refs, sheet };
}

const TRAVELER_1 = 'api/mes/orders/MO-1/traveler';
const TRAVELER_2 = 'api/mes/orders/MO-2/traveler';

describe('製造現場の帳票の読み込み', () => {
  it('指図を変えたら、新しい帳票が届いて描画が終わるまで、前の帳票を表示せず印刷もできない', async () => {
    const { orderNo, sheet } = setup('MO-1');
    await respond(TRAVELER_1, documentOf('MO-1'));
    sheet.onRendered.value([]);
    expect(sheet.canPrint.value).toBe(true);

    orderNo.value = 'MO-2';
    await nextTick();
    expect(sheet.data.value).toBeUndefined();
    expect(sheet.definition.value).toBeUndefined();
    expect(sheet.checked.value).toBeUndefined();
    expect(sheet.canPrint.value).toBe(false);

    await respond(TRAVELER_2, documentOf('MO-2'));
    expect(sheet.data.value?.title).toBe('MO-2 第1版');
    expect(sheet.canPrint.value).toBe(false);
    sheet.onRendered.value([]);
    expect(sheet.canPrint.value).toBe(true);
  });

  it('帳票を変えたあとに前の帳票の応答が届いても、前の帳票は表示しない', async () => {
    const { orderNo, sheet } = setup('MO-1');
    orderNo.value = 'MO-2';
    await nextTick();
    await respond(TRAVELER_2, documentOf('MO-2'));
    await respond(TRAVELER_1, documentOf('MO-1'));
    expect(sheet.data.value?.title).toBe('MO-2 第1版');
  });

  it('読み直しに失敗したら、前の帳票を表示せず印刷もできない', async () => {
    const { revision, sheet } = setup('MO-1');
    await respond(TRAVELER_1, documentOf('MO-1'));
    sheet.onRendered.value([]);

    revision.value = 2;
    await nextTick();
    await fail(TRAVELER_1, 'サーバに接続できません');
    expect(sheet.error.value).toBe('サーバに接続できません');
    expect(sheet.definition.value).toBeUndefined();
    expect(sheet.canPrint.value).toBe(false);
  });

  it('実績が進んだときの読み直しでは、表示は残し、新しい帳票の描画が終わるまで印刷できない', async () => {
    const { revision, sheet } = setup('MO-1');
    await respond(TRAVELER_1, documentOf('MO-1'));
    sheet.onRendered.value([]);

    revision.value = 2;
    await nextTick();
    // モニタの表示がちらつかないよう、同じ帳票の読み直しのあいだは前の版を出したままにする。
    expect(sheet.data.value?.title).toBe('MO-1 第1版');
    expect(sheet.canPrint.value).toBe(false);

    await respond(TRAVELER_1, documentOf('MO-1', 2));
    expect(sheet.data.value?.title).toBe('MO-1 第2版');
    expect(sheet.canPrint.value).toBe(false);
    sheet.onRendered.value([]);
    expect(sheet.canPrint.value).toBe(true);
  });

  it('指図がなくなったら、何も表示しない', async () => {
    const { orderNo, sheet } = setup('MO-1');
    await respond(TRAVELER_1, documentOf('MO-1'));
    orderNo.value = undefined;
    await nextTick();
    expect(sheet.data.value).toBeUndefined();
    expect(sheet.canPrint.value).toBe(false);
  });

  describe('読み込みに失敗したあと', () => {
    const RETRY_WAIT_MS = 60_000;

    /** 失敗してから、読み直しが始まるまで進める。始まった要求の数を返す。 */
    async function waitForRetry(): Promise<number> {
      const before = pending.length;
      await vi.advanceTimersByTimeAsync(RETRY_WAIT_MS);
      return pending.length - before;
    }
    /** 待っている要求を失敗させる。時計を止めているので、flush ではなくタイマーで続きを進める。 */
    async function failLast(message: string): Promise<void> {
      pending.at(-1)?.reject(new Error(message));
      await vi.advanceTimersByTimeAsync(0);
    }

    beforeEach(() => void vi.useFakeTimers());
    afterEach(() => void vi.useRealTimers());

    it('実績が変わらなくても、間を置いて読み直し、届いたら表示する', async () => {
      const { sheet } = setup('MO-1');
      await failLast('サーバに接続できません');
      expect(await waitForRetry()).toBe(1);
      await failLast('サーバに接続できません');
      expect(await waitForRetry()).toBe(1);
      pending.at(-1)?.resolve(documentOf('MO-1'));
      await vi.advanceTimersByTimeAsync(0);
      expect(sheet.data.value?.title).toBe('MO-1 第1版');
      expect(sheet.error.value).toBe('');
      // 届いたら、もう読み直さない。
      expect(await waitForRetry()).toBe(0);
    });

    it('読み直しているあいだも、失敗した理由を出したままにする', async () => {
      const { sheet } = setup('MO-1');
      await failLast('サーバに接続できません');
      expect(await waitForRetry()).toBe(1);
      expect(sheet.error.value).toBe('サーバに接続できません');
    });

    it('画面を閉じたら、読み直さない', async () => {
      setup('MO-1');
      await failLast('サーバに接続できません');
      scope.stop();
      expect(await waitForRetry()).toBe(0);
    });
  });
});
