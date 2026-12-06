import { cpSync, createReadStream, statSync } from 'node:fs';
import type { IncomingMessage, ServerResponse } from 'node:http';
import { extname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { defineConfig, type Plugin } from 'vite';

/**
 * ライブラリは、ビルドした dist ではなくソースを直接読み込む。
 * ライブラリをビルドしなくても作例を起動でき、ライブラリを直したときも画面にすぐ反映される。
 * 業務アプリでは、通常どおりパッケージ（dist）を使う。
 */
const librarySource = (path: string): string =>
  fileURLToPath(new URL(`../../../packages/${path}`, import.meta.url));

/** 帳票の置き場。サーバ（backend）も同じフォルダの帳票定義で PDF を作る。 */
const FORMS_DIRECTORY = fileURLToPath(new URL('../forms/', import.meta.url));

/** サーバ（backend）の場所。開発中は /api をここへ中継する。 */
const BACKEND = process.env['BUSINESS_APP_BACKEND'] ?? 'http://localhost:8080';

const CONTENT_TYPES: Readonly<Record<string, string>> = {
  '.json': 'application/json',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
};

/** 帳票の置き場のファイルを /forms/ で返す。置き場の外のファイルは返さない。 */
function serveForms(request: IncomingMessage, response: ServerResponse, next: () => void): void {
  const path = decodeURIComponent(new URL(request.url ?? '/', 'http://localhost').pathname);
  const file = resolve(FORMS_DIRECTORY, `.${path}`);
  const inside = !relative(FORMS_DIRECTORY, file).startsWith('..');
  if (!inside || !statSync(file, { throwIfNoEntry: false })?.isFile()) {
    next();
    return;
  }
  response.setHeader('content-type', CONTENT_TYPES[extname(file)] ?? 'application/octet-stream');
  response.setHeader('cache-control', 'no-cache');
  createReadStream(file).pipe(response);
}

/**
 * 帳票の置き場（examples/business-app/forms）を、画面から /forms/ で読めるようにする。
 * 開発中はそのまま返し、ビルドでは dist/forms に写す（サーバがなくても帳票の見本を開けるように）。
 */
function sharedForms(): Plugin {
  let outDirectory = '';
  return {
    name: 'business-app-forms',
    configResolved(config) {
      outDirectory = resolve(config.root, config.build.outDir);
    },
    configureServer(server) {
      server.middlewares.use('/forms', serveForms);
    },
    closeBundle() {
      cpSync(FORMS_DIRECTORY, join(outDirectory, 'forms'), { recursive: true });
    },
  };
}

export default defineConfig({
  // 相対パスで出力し、どこに置いても動くようにする（サーバの配信、S3 などの静的ホスティング）。
  base: './',
  plugins: [vue(), sharedForms()],
  resolve: {
    alias: [
      { find: '@paperloom/vue/style.css', replacement: librarySource('vue/src/paperloom.css') },
      { find: /^@paperloom\/vue$/, replacement: librarySource('vue/src/index.ts') },
      { find: /^@paperloom\/core$/, replacement: librarySource('core/src/index.ts') },
    ],
  },
  server: {
    proxy: { '/api': { target: BACKEND } },
  },
  build: {
    // バーコード生成（bwip-js）が全種類の符号化を含むため、1ファイルが大きくなる。想定どおりなので警告の上限を上げる。
    chunkSizeWarningLimit: 1500,
  },
});
