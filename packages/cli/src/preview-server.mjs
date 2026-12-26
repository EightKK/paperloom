// 帳票プレビューの画面を配信するサーバ。Vite を使わず、ビルド済みの画面を返す。
import { once } from 'node:events';
import { watch } from 'node:fs';
import { createServer } from 'node:http';
import { join } from 'node:path';
import { SettingsError } from './errors.mjs';
import { createPreviewFiles } from './lib/preview-files.mjs';
import { serveStatic } from './lib/static-server.mjs';
import { WEB_DIRECTORY } from './tool.mjs';

/** この端末から開いたときの Host。 */
const LOCAL_HOST = /^(?:127\.0\.0\.1|localhost)(?::\d+)?$/;

/**
 * プレビューのサーバを起動する。
 *
 * @param {string} folder 開くフォルダ（絶対パス）
 * @param {number} port ポート。0 なら空いているもの
 * @returns {Promise<{ url: string, close: () => void }>}
 * @throws {SettingsError} ポートが使われているとき
 * @example const { url } = await startPreviewServer('/work/forms', 5180)
 */
export async function startPreviewServer(folder, port) {
  const files = createPreviewFiles(folder);
  const server = createServer((request, response) => {
    // 外部のサイトが自分の名前を 127.0.0.1 に向けて、帳票を読み出すことを防ぐ（DNS リバインディング）。
    if (!LOCAL_HOST.test(request.headers.host ?? '')) {
      response.writeHead(403).end();
      return;
    }
    files.handle(request, response, () => {
      if (request.url?.split('?')[0] === '/') request.url = '/preview.html';
      serveStatic(WEB_DIRECTORY, {}, request, response);
    });
  });
  server.listen(port, '127.0.0.1');
  await once(server, 'listening').catch((/** @type {NodeJS.ErrnoException} */ error) => {
    if (error.code !== 'EADDRINUSE') throw error;
    throw new SettingsError(`ポート ${port} は使われています。--port で別の番号を指定してください`);
  });
  const watcher = watch(folder, { recursive: true }, (_event, name) => {
    if (name !== null) files.notify(join(folder, name));
  });
  // 監視しているフォルダの中が消えたときなどの失敗で、サーバごと止まらないようにする。
  watcher.on('error', (error) => console.error(`変更の監視に失敗しました：${error.message}`));
  const address = server.address();
  const actualPort = typeof address === 'object' && address !== null ? address.port : port;
  return {
    url: `http://127.0.0.1:${actualPort}/`,
    close() {
      watcher.close();
      server.close();
      server.closeAllConnections();
    },
  };
}
