/**
 * サーバ（Spring Boot）の API を呼ぶ。URL は画面の場所からの相対パスにする（サーバが画面も配信するときも、
 * 開発用のサーバ（Vite）が /api をサーバに中継するときも、同じ書き方で動く）。
 */

export function apiUrl(path: string): string {
  return new URL(path, document.baseURI).href;
}

/**
 * サーバの誤り。RFC 9457 の detail（画面に出せる文）を message にする。
 * problem には、応答の本文（RFC 9457 の拡張の項目を含む）を入れる。プリンタへ送れなかったときの
 * documentSent のように、誤りの種類ごとの項目を画面が読むため。
 */
export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    readonly problem: Readonly<Record<string, unknown>> = {},
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

/** 誤りの応答の本文を読む。JSON のオブジェクトでなければ（HTML の誤りの画面など）空にする。 */
async function problemOf(response: Response): Promise<Readonly<Record<string, unknown>>> {
  const body: unknown = await response.json().catch(() => undefined);
  return typeof body === 'object' && body !== null && !Array.isArray(body)
    ? (body as Record<string, unknown>)
    : {};
}

function textOf(value: unknown): string | undefined {
  return typeof value === 'string' ? value : undefined;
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
    const problem = await problemOf(response);
    throw new ApiError(
      textOf(problem.detail) ?? textOf(problem.title) ?? `サーバの誤り（HTTP ${response.status}）`,
      response.status,
      problem,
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
