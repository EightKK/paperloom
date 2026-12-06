import type { Issue } from '@paperloom/core';
import { describe, expect, it } from 'vitest';
import { useLatestLoad } from '../src/use-latest-load.js';

/**
 * 帳票を選び直したときに、選んでいない帳票を表示・印刷しないことを確かめる。
 * 前に選んだ帳票の応答があとから届く場面は、解決を遅らせた Promise で作る。
 */

interface Deferred<T> {
  readonly promise: Promise<T>;
  resolve(value: T): void;
  reject(reason: unknown): void;
}

function defer<T>(): Deferred<T> {
  let resolve!: (value: T) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<T>((onResolve, onReject) => {
    resolve = onResolve;
    reject = onReject;
  });
  return { promise, resolve, reject };
}

/** 待っている Promise の続きを、すべて進める。 */
function flush(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 0));
}

interface Form {
  readonly name: string;
  readonly issues: readonly Issue[];
}

const WARNING: Issue = {
  severity: 'warning',
  code: 'render.text_overflow',
  path: '/layout/0',
  message: '文字が枠からはみ出しています',
};
const ERROR: Issue = { ...WARNING, severity: 'error' };

function formNamed(name: string, issues: readonly Issue[] = []): Form {
  return { name, issues };
}

function setup() {
  return useLatestLoad<Form>((form) => form.issues);
}

/** 帳票を読み込み、描画の完了まで済ませる。 */
async function loadAndRender(load: ReturnType<typeof setup>, form: Form): Promise<void> {
  await load.load(async () => form);
  load.onRendered.value([]);
}

describe('最後に始めた読み込みだけを使う', () => {
  it('A を選んでから B を選び、A の応答があとから届いても B のままにする', async () => {
    const load = setup();
    const a = defer<Form>();
    const b = defer<Form>();
    void load.load(() => a.promise);
    void load.load(() => b.promise);
    b.resolve(formNamed('B'));
    await flush();
    a.resolve(formNamed('A'));
    await flush();
    expect(load.value.value?.name).toBe('B');
    expect(load.isLoading.value).toBe(false);
  });

  it('古い読み込みの失敗は、新しい読み込みの結果を消さない', async () => {
    const load = setup();
    const a = defer<Form>();
    void load.load(() => a.promise);
    await load.load(async () => formNamed('B'));
    a.reject(new Error('A を読み込めませんでした'));
    await flush();
    expect(load.value.value?.name).toBe('B');
    expect(load.error.value).toBe('');
  });

  it('読み込み中は前の帳票を表示せず、印刷もできない', async () => {
    const load = setup();
    await loadAndRender(load, formNamed('A'));
    expect(load.canPrint.value).toBe(true);
    const b = defer<Form>();
    void load.load(() => b.promise);
    expect(load.value.value).toBeUndefined();
    expect(load.isLoading.value).toBe(true);
    expect(load.canPrint.value).toBe(false);
  });

  it('読み込みに失敗したら、前の帳票を表示せず、印刷もできない', async () => {
    const load = setup();
    await loadAndRender(load, formNamed('A'));
    await load.load(async () => {
      throw new Error('B を読み込めませんでした');
    });
    expect(load.value.value).toBeUndefined();
    expect(load.error.value).toBe('B を読み込めませんでした');
    expect(load.isLoading.value).toBe(false);
    expect(load.canPrint.value).toBe(false);
  });

  it('clear で、読み込み中の結果を捨てて何も表示しない', async () => {
    const load = setup();
    const a = defer<Form>();
    void load.load(() => a.promise);
    load.clear();
    a.resolve(formNamed('A'));
    await flush();
    expect(load.value.value).toBeUndefined();
    expect(load.isLoading.value).toBe(false);
  });
});

describe('印刷できるのは、今の選択の帳票の描画が終わってから', () => {
  it('結果が届いても、描画が終わるまでは印刷できない', async () => {
    const load = setup();
    await load.load(async () => formNamed('A'));
    expect(load.canPrint.value).toBe(false);
    load.onRendered.value([WARNING]);
    expect(load.canPrint.value).toBe(true);
    expect(load.renderIssues.value).toEqual([WARNING]);
  });

  it('前の帳票の描画の完了を、新しい帳票の完了として扱わない', async () => {
    const load = setup();
    await load.load(async () => formNamed('A'));
    // A を描いている途中で B を選び、B が届いたあとに A の描画の完了が届く。
    const renderedA = load.onRendered.value;
    await load.load(async () => formNamed('B'));
    renderedA([ERROR]);
    expect(load.canPrint.value).toBe(false);
    expect(load.renderIssues.value).toEqual([]);
    load.onRendered.value([]);
    expect(load.canPrint.value).toBe(true);
  });

  it('帳票の検証か描画にエラーがあれば印刷できない', async () => {
    const withDataError = setup();
    await loadAndRender(withDataError, formNamed('A', [ERROR]));
    expect(withDataError.canPrint.value).toBe(false);

    const withRenderError = setup();
    await withRenderError.load(async () => formNamed('A', [WARNING]));
    withRenderError.onRendered.value([ERROR]);
    expect(withRenderError.canPrint.value).toBe(false);
  });

  it('前の結果を残す読み直しでは、表示は残すが、新しい結果の描画が終わるまで印刷できない', async () => {
    const load = setup();
    await load.load(async () => formNamed('A'));
    load.onRendered.value([WARNING]);
    const next = defer<Form>();
    void load.load(() => next.promise, { keepsShown: true });
    expect(load.value.value?.name).toBe('A');
    expect(load.canPrint.value).toBe(false);

    next.resolve(formNamed('A2'));
    await flush();
    expect(load.value.value?.name).toBe('A2');
    // 新しい描画が終わるまでは、前の描画の診断を出したまま、印刷は止める。
    expect(load.renderIssues.value).toEqual([WARNING]);
    expect(load.canPrint.value).toBe(false);
    load.onRendered.value([]);
    expect(load.canPrint.value).toBe(true);
  });
});
