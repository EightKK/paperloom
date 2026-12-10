import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError, postJson } from '../src/api/http.js';

/**
 * サーバの誤りの受け取り方。RFC 9457 の detail を文にし、拡張の項目（documentSent など）も画面が読めるように残す。
 * テストの環境（node）には document がないので、apiUrl が使う document.baseURI を用意する。
 */

function answer(status: number, body: string): void {
  vi.stubGlobal('document', { baseURI: 'http://localhost/' });
  vi.stubGlobal(
    'fetch',
    vi.fn(() => Promise.resolve(new Response(body, { status }))),
  );
}

afterEach(() => {
  vi.unstubAllGlobals();
});

async function errorOf(promise: Promise<unknown>): Promise<ApiError> {
  const error: unknown = await promise.catch((cause: unknown) => cause);
  expect(error).toBeInstanceOf(ApiError);
  return error as ApiError;
}

describe('サーバの誤り', () => {
  it('detail を文にし、拡張の項目を problem に残す', async () => {
    answer(
      502,
      JSON.stringify({
        title: 'プリンタへ送れませんでした',
        detail: '通信の途中で切れました',
        reason: 'CONNECTION_LOST',
        documentSent: true,
      }),
    );
    const error = await errorOf(postJson('api/samples/print?printer=label'));
    expect(error.message).toBe('通信の途中で切れました');
    expect(error.status).toBe(502);
    expect(error.problem.reason).toBe('CONNECTION_LOST');
    expect(error.problem.documentSent).toBe(true);
  });

  it('本文が JSON のオブジェクトでなければ、HTTP の状態を文にする', async () => {
    answer(500, 'null');
    const error = await errorOf(postJson('api/x'));
    expect(error.message).toBe('サーバの誤り（HTTP 500）');
    expect(error.problem).toEqual({});
  });
});
