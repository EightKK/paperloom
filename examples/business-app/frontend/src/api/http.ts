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

/** 要求を送り、成功した応答を返す。接続できないときと、サーバが誤りを返したときは ApiError にする。 */
async function request(path: string, init?: RequestInit): Promise<Response> {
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
  return response;
}

export async function getJson<T>(path: string): Promise<T> {
  return (await (await request(path)).json()) as T;
}

export async function postJson<T>(path: string, body?: unknown): Promise<T> {
  const response = await request(path, {
    method: 'POST',
    headers: body === undefined ? undefined : { 'content-type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  return (await response.json()) as T;
}

/** ファイル（サーバの PDF など）を受け取る。誤りは getJson と同じく ApiError にする。 */
export async function getBlob(path: string): Promise<Blob> {
  return (await request(path)).blob();
}

/** 誤りを画面に出す文にする。 */
export function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}
