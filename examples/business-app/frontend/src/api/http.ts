/**
 * サーバ（Spring Boot）の API を呼ぶ。URL は画面の場所からの相対パスにする（サーバが画面も配信するときも、
 * 開発用のサーバ（Vite）が /api をサーバに中継するときも、同じ書き方で動く）。
 */

export function apiUrl(path: string): string {
  return new URL(path, document.baseURI).href;
}

/** サーバの誤り。RFC 9457 の detail（画面に出せる文）を message にする。 */
export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response;
  try {
    response = await fetch(apiUrl(path), { cache: 'no-store', ...init });
  } catch {
    throw new ApiError('サーバに接続できません（backend を起動してください）', 0);
  }
  if (!response.ok) {
    const problem = (await response.json().catch(() => ({}))) as {
      detail?: string;
      title?: string;
    };
    throw new ApiError(
      problem.detail ?? problem.title ?? `サーバの誤り（HTTP ${response.status}）`,
      response.status,
    );
  }
  return (await response.json()) as T;
}

export function getJson<T>(path: string): Promise<T> {
  return request<T>(path);
}

export function postJson<T>(path: string, body?: unknown): Promise<T> {
  return request<T>(path, {
    method: 'POST',
    headers: body === undefined ? undefined : { 'content-type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

/** 誤りを画面に出す文にする。 */
export function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}
