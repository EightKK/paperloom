// 指定したフォルダ（帳票定義・印字データ・画像の置き場）を、プレビューの画面から読めるようにする。
// ファイルが保存されたら画面に知らせ、画面はその場で描き直す。開発用なので、フォルダの外のファイルは返さないことだけを
// 守り、認証などは持たない。フォルダの外は、パスの形（..・別のドライブ）だけでなく、リンク（シンボリックリンク・
// ジャンクション）をたどった実際の場所でも確かめる。
//
// 静的ファイルサーバー（static-server.mjs）と作例の開発サーバ（examples/business-app/frontend/forms-middleware.ts）にも、
// ファイルの種類の表とファイルを返す処理がある。返すもの（画面全体か、置き場だけか）と、ないファイルの扱いが違うので
// 分けている。どれかを直すときは、ほかの2つにも同じ問題がないか確かめる。
import { readdirSync, realpathSync, statSync } from 'node:fs';
import { open } from 'node:fs/promises';
import { extname, isAbsolute, join, relative, resolve, sep } from 'node:path';
import { pipeline } from 'node:stream';
import { PREVIEW_EVENTS_URL, PREVIEW_FILE_PREFIX, PREVIEW_FILES_URL } from './preview-protocol.mjs';

/** @typedef {import('node:http').IncomingMessage} IncomingMessage */
/** @typedef {import('node:http').ServerResponse} ServerResponse */

/** @type {Readonly<Record<string, string>>} */
const CONTENT_TYPES = {
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
};

/** 一覧に含めないフォルダ。リポジトリ全体を指定されても、依存ライブラリまで読まないようにする。 */
const SKIPPED_DIRECTORIES = new Set(['node_modules', 'dist', 'target', 'output']);

/** 一覧に含める JSON の数の上限。誤って大きなフォルダを指定したときに画面が固まらないようにする。 */
const MAX_FILES = 2000;

/**
 * プレビューの画面の要求に答える処理を作る。Vite の開発サーバにも、Node.js の HTTP サーバにも組み込める。
 *
 * @param {string} root 開くフォルダ（絶対パス）
 * @returns {{ handle: (request: IncomingMessage, response: ServerResponse, next: () => void) => void, notify: (file: string) => void }}
 *   handle は、プレビューの場所でない要求を next に回す。notify は、変わったファイル（絶対パス）を画面に知らせる
 * @example const { handle, notify } = createPreviewFiles('/work/forms')
 */
export function createPreviewFiles(root) {
  /** @type {Set<ServerResponse>} */
  const listeners = new Set();
  return {
    handle(request, response, next) {
      const url = request.url ?? '/';
      const pathname = url.split('?')[0];
      if (pathname === PREVIEW_FILES_URL) {
        sendList(root, response);
      } else if (pathname === PREVIEW_EVENTS_URL) {
        response.writeHead(200, {
          'content-type': 'text/event-stream',
          'cache-control': 'no-store',
        });
        // 1バイトも送らないと、つながったことが画面に伝わらない。
        response.write(':\n\n');
        listeners.add(response);
        response.on('close', () => listeners.delete(response));
      } else if (url.startsWith(PREVIEW_FILE_PREFIX)) {
        serveFile(root, url.slice(PREVIEW_FILE_PREFIX.length - 1), response, next);
      } else {
        next();
      }
    },
    notify(file) {
      if (!isInside(root, file)) return;
      const path = toPosix(relative(root, file));
      if (path.split('/').some(isSkipped)) return;
      for (const response of listeners) response.write(`data: ${JSON.stringify({ path })}\n\n`);
    },
  };
}

/**
 * @param {string} root 開いたフォルダ
 * @param {ServerResponse} response 応答
 */
function sendList(root, response) {
  response.setHeader('content-type', CONTENT_TYPES['.json'] ?? '');
  response.setHeader('cache-control', 'no-store');
  response.end(JSON.stringify({ root, files: listJsonFiles(root) }));
}

/**
 * 画面が求めたファイルを返す。フォルダの外・ない・読めないパスは next に回す。
 *
 * @param {string} root 開いたフォルダ
 * @param {string} url PREVIEW_FILE_PREFIX より後ろの部分（/ で始まる）
 * @param {ServerResponse} response 応答
 * @param {() => void} next 返すファイルがないときの処理
 */
export function serveFile(root, url, response, next) {
  const file = resolvePreviewFile(root, url);
  if (file === undefined) {
    next();
    return;
  }
  void sendFile(file, response).catch(() => {
    if (response.headersSent) response.destroy();
    else response.writeHead(500).end();
  });
}

/**
 * @param {string} file ファイル
 * @param {ServerResponse} response 応答
 */
async function sendFile(file, response) {
  // 先に開けるかを確かめる。エディタが保存している途中のファイル（Windows の EBUSY・EPERM）は開けないことがあり、
  // 読み始めてから失敗すると、ストリームの error を受ける人がいなくて開発サーバごと止まる。
  // 失敗を返しても、保存が終われば変更の知らせで画面が読み直す。
  const handle = await open(file, 'r').catch(() => undefined);
  if (handle === undefined) {
    response.writeHead(500).end();
    return;
  }
  response.setHeader('content-type', contentTypeOf(file));
  response.setHeader('cache-control', 'no-store');
  // 読む途中の失敗や画面の切断では、pipeline が両方を閉じる（ファイルも閉じる）。
  pipeline(handle.createReadStream(), response, () => undefined);
}

/**
 * 画面が求めたパスを、開いたフォルダの中のファイルの実際の場所にする。
 * フォルダの外を指す（..・別のドライブ・外を指すリンク）、ない、ファイルでない、% の書き方が誤っているときは undefined。
 *
 * @param {string} root 開いたフォルダ（それ自体がリンクでもよい）
 * @param {string} requestUrl 画面が求めたパス（エスケープされたまま。例：/definitions/%E7%8F%BE.json）
 * @returns {string | undefined} ファイルの実際の場所（リンクをたどった先）
 * @example resolvePreviewFile('/work/forms', '/definitions/a.json') // '/work/forms/definitions/a.json'
 */
export function resolvePreviewFile(root, requestUrl) {
  const path = decodedPathOf(requestUrl);
  if (path === undefined) return undefined;
  const file = resolve(root, `.${path}`);
  if (!isInside(root, file)) return undefined;
  // パスの形が中でも、フォルダの中のリンクが外を指すことがある。リンクをたどった実際の場所どうしで比べる。
  const realRoot = realPathOf(root);
  const realFile = realPathOf(file);
  if (realRoot === undefined || realFile === undefined || !isInside(realRoot, realFile)) {
    return undefined;
  }
  return statSync(realFile, { throwIfNoEntry: false })?.isFile() === true ? realFile : undefined;
}

/**
 * @param {string} requestUrl 画面が求めたパス
 * @returns {string | undefined} URL のパス。「100%-x.json」のように % の後ろが文字の番号でないときは undefined
 */
function decodedPathOf(requestUrl) {
  try {
    return decodeURIComponent(new URL(requestUrl, 'http://localhost').pathname);
  } catch {
    return undefined;
  }
}

/**
 * @param {string} path 場所
 * @returns {string | undefined} リンクをたどった実際の場所。ない、または場所として読めない（NUL を含むなど）ときは undefined
 */
function realPathOf(path) {
  try {
    return realpathSync(path);
  } catch {
    return undefined;
  }
}

/**
 * ファイルの種類（content-type）。拡張子の大文字・小文字は問わない。
 * 種類が合わないと、画面は logo.SVG のような画像を描かず、画像がないという診断を誤って出すため。
 *
 * @param {string} file ファイルの名前
 * @returns {string} content-type
 * @example contentTypeOf('logo.SVG') // 'image/svg+xml'
 */
export function contentTypeOf(file) {
  return CONTENT_TYPES[extname(file).toLowerCase()] ?? 'application/octet-stream';
}

/**
 * フォルダの下の JSON を、フォルダからの相対パス（区切りは /）で返す。
 * リンク（シンボリックリンク・ジャンクション）はたどらない。フォルダの外を指していることがあり、
 * 自分の上のフォルダを指すリンクでは、いつまでも終わらなくなるため。
 *
 * @param {string} root 開いたフォルダ
 * @returns {string[]} 名前の順
 * @example listJsonFiles('/work/forms') // ['catalog.json', 'definitions/a.json']
 */
export function listJsonFiles(root) {
  /** @type {string[]} */
  const files = [];
  /** @param {string} directory */
  const visit = (directory) => {
    for (const entry of readdirSync(directory, { withFileTypes: true })) {
      if (files.length >= MAX_FILES) return;
      const path = join(directory, entry.name);
      if (entry.isDirectory() && !isSkipped(entry.name)) visit(path);
      else if (entry.isFile() && entry.name.endsWith('.json'))
        files.push(toPosix(relative(root, path)));
    }
  };
  visit(root);
  return files.sort();
}

/**
 * @param {string} name フォルダかファイルの名前
 * @returns {boolean} 一覧に含めないか
 */
function isSkipped(name) {
  return name.startsWith('.') || SKIPPED_DIRECTORIES.has(name);
}

/**
 * @param {string} root フォルダ
 * @param {string} file ファイル
 * @returns {boolean} フォルダの中か
 */
function isInside(root, file) {
  const path = relative(root, file);
  // 別のドライブ（Windows）だと relative は絶対パスを返すので、それも外として扱う。
  return path !== '' && !path.startsWith('..') && !isAbsolute(path);
}

/**
 * @param {string} path OS の区切りのパス
 * @returns {string} / 区切りのパス。Windows でも画面には / 区切りで渡す
 */
function toPosix(path) {
  return path.split(sep).join('/');
}
