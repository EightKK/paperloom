import { readdirSync, realpathSync, statSync } from 'node:fs';
import { open } from 'node:fs/promises';
import type { IncomingMessage, ServerResponse } from 'node:http';
import { extname, isAbsolute, join, relative, resolve, sep } from 'node:path';
import { pipeline } from 'node:stream';
import type { Plugin, ViteDevServer } from 'vite';
import {
  PREVIEW_CHANGE_EVENT,
  PREVIEW_FILE_PREFIX,
  PREVIEW_FILES_URL,
  type PreviewChange,
  type PreviewFileList,
} from '../src/sources/preview-protocol.js';

/**
 * 指定したフォルダ（帳票定義・印字データ・画像の置き場）を、プレビューの画面から読めるようにする。
 * ファイルが保存されたら画面に知らせ、画面はその場で描き直す。
 * 開発用のツールなので、フォルダの外のファイルは返さないことだけを守り、認証などは持たない。
 * フォルダの外は、パスの形（..・別のドライブ）だけでなく、リンク（シンボリックリンク・ジャンクション）を
 * たどった実際の場所でも確かめる。
 *
 * 確認用のスクリプト（scripts/lib/static-server.mjs）と作例の開発サーバ（examples/business-app/frontend/forms-middleware.ts）
 * にも、ファイルの種類の表とファイルを返す処理がある。まとめないのは、依存の向き（開発標準 2章）のため。tools は表で
 * 下の段にある scripts に依存できず、作例（examples）も依存してよいものにない。作例も表で上の段なので tools に
 * 依存できない。3つが依存できる共通の置き場もない（core は Node.js を使わない）。
 * どれかを直すときは、ほかの2つにも同じ問題がないか確かめる。
 */

const CONTENT_TYPES: Readonly<Record<string, string>> = {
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

export function previewFiles(rootDirectory: string): Plugin {
  const root = resolve(rootDirectory);
  return {
    name: 'paperloom-preview-files',
    configureServer(server) {
      server.middlewares.use(PREVIEW_FILES_URL, (_request, response) => {
        const body: PreviewFileList = { root, files: listJsonFiles(root) };
        response.setHeader('content-type', CONTENT_TYPES['.json'] ?? '');
        response.setHeader('cache-control', 'no-store');
        response.end(JSON.stringify(body));
      });
      server.middlewares.use(PREVIEW_FILE_PREFIX, (request, response, next) =>
        serveFile(root, request, response, next),
      );
      watchFolder(server, root);
    },
  };
}

/**
 * 画面が求めたファイルを返す（connect のミドルウェア）。フォルダの外・ない・読めないパスは next に回す。
 *
 * @param root 開いたフォルダ
 * @param request connect は、登録した場所（PREVIEW_FILE_PREFIX）より後ろの部分を request.url に入れて渡す
 */
export function serveFile(
  root: string,
  request: IncomingMessage,
  response: ServerResponse,
  next: () => void,
): void {
  const file = resolvePreviewFile(root, request.url ?? '/');
  if (file === undefined) {
    next();
    return;
  }
  void sendFile(file, response).catch(() => {
    if (response.headersSent) response.destroy();
    else response.writeHead(500).end();
  });
}

async function sendFile(file: string, response: ServerResponse): Promise<void> {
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
 * @param root 開いたフォルダ（それ自体がリンクでもよい）
 * @param requestUrl 画面が求めたパス（エスケープされたまま。例：/definitions/%E7%8F%BE.json）
 * @returns ファイルの実際の場所（リンクをたどった先）
 */
export function resolvePreviewFile(root: string, requestUrl: string): string | undefined {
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

/** URL のパスを読む。「100%-x.json」のように % の後ろが文字の番号でないときは undefined。 */
function decodedPathOf(requestUrl: string): string | undefined {
  try {
    return decodeURIComponent(new URL(requestUrl, 'http://localhost').pathname);
  } catch {
    return undefined;
  }
}

/** リンクをたどった実際の場所。ない、または場所として読めない（NUL を含むなど）ときは undefined。 */
function realPathOf(path: string): string | undefined {
  try {
    return realpathSync(path);
  } catch {
    return undefined;
  }
}

/**
 * ファイルの種類（content-type）。拡張子の大文字・小文字は問わない。
 * 種類が合わないと、画面は logo.SVG のような画像を描かず、画像がないという診断を誤って出すため。
 */
export function contentTypeOf(file: string): string {
  return CONTENT_TYPES[extname(file).toLowerCase()] ?? 'application/octet-stream';
}

function watchFolder(server: ViteDevServer, root: string): void {
  server.watcher.add(root);
  const notify = (file: string): void => {
    if (!isInside(root, file)) return;
    const change: PreviewChange = { path: toPosix(relative(root, file)) };
    server.ws.send({ type: 'custom', event: PREVIEW_CHANGE_EVENT, data: change });
  };
  server.watcher.on('change', notify);
  server.watcher.on('add', notify);
  server.watcher.on('unlink', notify);
}

/**
 * フォルダの下の JSON を、フォルダからの相対パス（区切りは /）で返す。
 * リンク（シンボリックリンク・ジャンクション）はたどらない。フォルダの外を指していることがあり、
 * 自分の上のフォルダを指すリンクでは、いつまでも終わらなくなるため。
 */
export function listJsonFiles(root: string): string[] {
  const files: string[] = [];
  const visit = (directory: string): void => {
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

function isSkipped(name: string): boolean {
  return name.startsWith('.') || SKIPPED_DIRECTORIES.has(name);
}

function isInside(root: string, file: string): boolean {
  const path = relative(root, file);
  // 別のドライブ（Windows）だと relative は絶対パスを返すので、それも外として扱う。
  return path !== '' && !path.startsWith('..') && !isAbsolute(path);
}

/** Windows でも画面には / 区切りで渡す。 */
function toPosix(path: string): string {
  return path.split(sep).join('/');
}
