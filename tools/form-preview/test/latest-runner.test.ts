import { describe, expect, it } from 'vitest';
import { createLatestRunner } from '../src/latest-runner.js';

/** 終わる時をテストで決められる処理。 */
function held<T>(): {
  promise: Promise<T>;
  resolve: (value: T) => void;
  reject: (error: unknown) => void;
} {
  let resolve: (value: T) => void = () => undefined;
  let reject: (error: unknown) => void = () => undefined;
  const promise = new Promise<T>((onResolve, onReject) => {
    resolve = onResolve;
    reject = onReject;
  });
  return { promise, resolve, reject };
}

describe('createLatestRunner', () => {
  it('最後に頼んだ処理の結果を返す', async () => {
    const runLatest = createLatestRunner();
    expect(await runLatest(async () => 'a')).toEqual({ kind: 'done', value: 'a' });
  });

  it('前に頼んだ処理が後から終わっても、その結果は捨てる', async () => {
    const runLatest = createLatestRunner();
    const older = held<string>();
    const newer = held<string>();
    const first = runLatest(() => older.promise);
    const second = runLatest(() => newer.promise);
    newer.resolve('newer');
    expect(await second).toEqual({ kind: 'done', value: 'newer' });
    older.resolve('older');
    expect(await first).toEqual({ kind: 'superseded' });
  });

  it('失敗も結果として返し、前に頼んだ処理の失敗は捨てる', async () => {
    const runLatest = createLatestRunner();
    const older = held<string>();
    const first = runLatest(() => older.promise);
    const second = runLatest(() => Promise.reject(new Error('読めません')));
    expect(await second).toEqual({ kind: 'failed', message: '読めません' });
    older.reject(new Error('前の失敗'));
    expect(await first).toEqual({ kind: 'superseded' });
  });

  it('Error でない失敗は文字列にする', async () => {
    const runLatest = createLatestRunner();
    expect(await runLatest(() => Promise.reject('だめ'))).toEqual({
      kind: 'failed',
      message: 'だめ',
    });
  });

  it('作った関数ごとに、別々に数える', async () => {
    const one = createLatestRunner();
    const other = createLatestRunner();
    const first = one(async () => 1);
    await other(async () => 2);
    expect(await first).toEqual({ kind: 'done', value: 1 });
  });
});
