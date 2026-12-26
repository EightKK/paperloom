// CLI と確認用のスクリプトが使う、小さな静的ファイルサーバー。127.0.0.1 だけで待ち受ける。
//
// プレビューのサーバ（preview-files.mjs）と、作例の開発サーバ（examples/business-app/frontend/forms-middleware.ts）にも、
// ファイルの種類の表と、ファイルを返す処理がある。返すものが違うので分けている（ここは画面全体で、ないファイルは 404。
// ほかの2つは帳票の置き場だけで、ないものは次の処理へ）。どれかを直すときは、ほかの2つにも同じ問題がないか確かめる。
import { once } from 'node:events';
import { open, stat } from 'node:fs/promises';
import { createServer } from 'node:http';
import { extname, isAbsolute, join, posix, relative } from 'node:path';
import { pipeline } from 'node:stream';

/** @type {Readonly<Record<string, string>>} */
const CONTENT_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript',
  '.css': 'text/css',
  '.json': 'application/json',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.svg': 'image/svg+xml',
  '.woff2': 'font/woff2',
  '.woff': 'font/woff',
};

/**
 * root のファイルを配信する。mounts で、URL の先頭部分ごとに別のフォルダを割り当てられる。
 *
 * @param {string} root 配信するフォルダ
 * @param {Readonly<Record<string, string>>} [mounts] URL の先頭部分ごとに割り当てるフォルダ
 * @returns {Promise<{ server: import('node:http').Server, url: string }>} 起動したサーバーと、そのURL（末尾に / 付き）
 * @example await startStaticServer('C:/app/dist', { '/__check/assets/': 'C:/forms' })
 */
export async function startStaticServer(root, mounts = {}) {
  const server = createServer((request, response) => serveStatic(root, mounts, request, response));
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  const address = server.address();
  // 127.0.0.1 のポートで待ち受けたので、アドレスは文字列（パイプの名前）ではなくポートを持つ。
  if (address === null || typeof address === 'string') {
    server.close();
    throw new Error(`静的サーバーのポートを読めません：${address}`);
  }
  return { server, url: `http://127.0.0.1:${address.port}/` };
}

/**
 * 1つの要求に、root か mounts のファイルを返す。
 *
 * @param {string} root 配信するフォルダ
 * @param {Readonly<Record<string, string>>} mounts URL の先頭部分ごとに割り当てるフォルダ
 * @param {import('node:http').IncomingMessage} request 要求
 * @param {import('node:http').ServerResponse} response 応答
 * @example createServer((request, response) => serveStatic('dist/web', {}, request, response))
 */
export function serveStatic(root, mounts, request, response) {
  // 応答の途中の失敗で、コマンドごと止まらないようにする（失敗はブラウザ側で読み込みの失敗として出る）。
  respond(root, mounts, request, response).catch(() => {
    if (response.headersSent) response.destroy();
    else response.writeHead(500).end();
  });
}

/**
 * @param {string} root 配信するフォルダ
 * @param {Readonly<Record<string, string>>} mounts URL の先頭部分ごとに割り当てるフォルダ
 * @param {import('node:http').IncomingMessage} request 要求
 * @param {import('node:http').ServerResponse} response 応答
 */
async function respond(root, mounts, request, response) {
  let file;
  try {
    file = resolveFile(root, mounts, new URL(request.url ?? '/', 'http://localhost').pathname);
  } catch (error) {
    // 「100%-x.json」のような、% の後ろが文字の番号でない URL は読めない。要求の誤りとして返す。
    if (!(error instanceof URIError)) throw error;
    response.writeHead(400).end();
    return;
  }
  if (file === undefined || !(await stat(file).catch(() => undefined))?.isFile()) {
    response.writeHead(404).end();
    return;
  }
  // 開けるかを先に確かめる。保存中のファイル（Windows の EBUSY・EPERM）や権限のないファイルは
  // 読み始めてから失敗し、そのままだとストリームの error を受ける人がいなくてプロセスが落ちる。
  const handle = await open(file, 'r').catch(() => undefined);
  if (handle === undefined) {
    response.writeHead(500).end();
    return;
  }
  const type = CONTENT_TYPES[extname(file).toLowerCase()] ?? 'application/octet-stream';
  response.writeHead(200, { 'content-type': type });
  // 読む途中の失敗やブラウザの切断では、pipeline が両方を閉じる（ファイルも閉じる）。
  pipeline(handle.createReadStream(), response, () => undefined);
}

/**
 * 割り当てたフォルダ（mounts の URL の先頭部分）の中のファイルを指す URL のパス。
 * ファイル名をそのまま URL に入れると、% の後ろは文字の番号として、# から後ろは URL の断片、
 * ? から後ろは問い合わせとして読まれ、別のファイルを指すか読めなくなるので、エスケープする。
 *
 * @param {string} prefix mounts の URL の先頭部分（例：/__check/definition/）
 * @param {string} fileName フォルダの直下のファイルの名前
 * @returns {string} URL のパス
 * @example mountedFileUrl('/__check/definition/', '100%-label.json') // '/__check/definition/100%25-label.json'
 */
export function mountedFileUrl(prefix, fileName) {
  return `${prefix}${encodeURIComponent(fileName)}`;
}

/**
 * URL のパスをファイルの場所にする。割り当てたフォルダの外を指すパスは受け付けない。
 * URL は常に「/」区切りなので posix で正規化し、ファイルの場所は OS の区切りで組み立てる（Windows 対応）。
 *
 * @param {string} root 配信するフォルダ
 * @param {Readonly<Record<string, string>>} mounts URL の先頭部分ごとに割り当てるフォルダ
 * @param {string} urlPathname URL のパス（エスケープされたまま）
 * @returns {string | undefined} ファイルの場所。割り当てたフォルダの外を指すときは undefined
 * @throws {URIError} % の書き方が誤っているとき
 * @example resolveFile('C:/app', {}, '/assets/index.js') // 'C:\\app\\assets\\index.js'
 */
export function resolveFile(root, mounts, urlPathname) {
  const pathname = posix.normalize(decodeURIComponent(urlPathname));
  for (const [prefix, directory] of Object.entries(mounts)) {
    if (pathname.startsWith(prefix)) {
      return insideOf(directory, pathname.slice(prefix.length));
    }
  }
  return insideOf(root, pathname.endsWith('/') ? `${pathname}index.html` : pathname);
}

/**
 * @param {string} directory フォルダ
 * @param {string} urlPath フォルダからの「/」区切りのパス
 * @returns {string | undefined} フォルダの中のファイルの場所。外を指すときは undefined
 */
function insideOf(directory, urlPath) {
  const file = join(directory, ...urlPath.split('/').filter(Boolean));
  const fromDirectory = relative(directory, file);
  const isInside = !fromDirectory.startsWith('..') && !isAbsolute(fromDirectory);
  return isInside ? file : undefined;
}
