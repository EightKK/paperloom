import { createReadStream, statSync } from 'node:fs';
import type { IncomingMessage, ServerResponse } from 'node:http';
import { extname, relative, resolve } from 'node:path';
import { pipeline } from 'node:stream';

/**
 * 作例の開発サーバ（vite.config.ts）が、帳票の置き場（samples）を /forms/ で返す処理。
 *
 * 帳票プレビュー（packages/cli/src/lib/preview-files.mjs）と確認用のスクリプト（packages/cli/src/lib/static-server.mjs）にも、
 * ファイルの種類の表とファイルを返す処理がある。まとめないのは、依存の向き（開発標準 2章）のため。表で examples より
 * 下の段にある tools と scripts には依存できず、3つが依存できる共通の置き場もない（core は Node.js を使わない）。
 * どれかを直すときは、ほかの2つにも同じ問題がないか確かめる。
 */

/** connect（Vite の開発サーバ）のミドルウェア。 */
export type Middleware = (
  request: IncomingMessage,
  response: ServerResponse,
  next: () => void,
) => void;

/** 帳票の置き場にあるファイルの種類。拡張子は小文字で引く。 */
const CONTENT_TYPES: Readonly<Record<string, string>> = {
  '.json': 'application/json',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
};

/**
 * 帳票の置き場のファイルを返すミドルウェアを作る。置き場の外のファイルとないファイルは返さず、次の処理に回す。
 * 帳票定義を直したらすぐ画面に出るよう、毎回確かめ直させる（no-cache）。
 *
 * @param formsDirectory 帳票の置き場（絶対パス）
 * @returns 登録した場所（/forms）より後ろのパスのファイルを返すミドルウェア
 * @example server.middlewares.use('/forms', createFormsMiddleware(FORMS_DIRECTORY));
 */
export function createFormsMiddleware(formsDirectory: string): Middleware {
  return (request, response, next) => {
    const path = decodedPathOf(request.url ?? '/');
    if (path === undefined) {
      // 「100%-x.json」のような、% の後ろが文字の番号でない URL は読めない。要求の誤りとして返す
      // （packages/cli/src/lib/static-server.mjs と同じ）。例外のままだと、開発サーバの 500 とエラーの記録になる。
      response.writeHead(400).end();
      return;
    }
    const file = resolve(formsDirectory, `.${path}`);
    const inside = !relative(formsDirectory, file).startsWith('..');
    if (!inside || !statSync(file, { throwIfNoEntry: false })?.isFile()) {
      next();
      return;
    }
    response.setHeader('content-type', contentTypeOf(file));
    response.setHeader('cache-control', 'no-cache');
    // 保存中のファイル（Windows の EBUSY・EPERM）は開くときに失敗する。誤りを受けずに pipe すると開発サーバの
    // プロセスごと落ちるので、開けてから返し始め、開けなければ 500 にする（packages/cli/src/lib/static-server.mjs と同じ）。
    // 読み始めた後の失敗では、pipeline が両方を閉じる。
    const stream = createReadStream(file);
    const failToOpen = (): void => {
      response.writeHead(500).end();
    };
    stream.once('error', failToOpen);
    stream.once('open', () => {
      stream.off('error', failToOpen);
      pipeline(stream, response, () => undefined);
    });
  };
}

/** URL のパスを読む。% の書き方が誤っているときと、ファイルの場所として使えない NUL を含むときは undefined。 */
function decodedPathOf(requestUrl: string): string | undefined {
  try {
    const path = decodeURIComponent(new URL(requestUrl, 'http://localhost').pathname);
    return path.includes('\0') ? undefined : path;
  } catch (error) {
    if (error instanceof URIError) return undefined;
    throw error;
  }
}

/**
 * ファイルの種類（content-type）。拡張子の大文字・小文字は問わない。
 * ブラウザは SVG を種類で見分けるので、種類が合わないと logo.SVG のような画像を描かないため。
 */
function contentTypeOf(file: string): string {
  return CONTENT_TYPES[extname(file).toLowerCase()] ?? 'application/octet-stream';
}
