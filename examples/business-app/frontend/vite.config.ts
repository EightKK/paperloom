import { cpSync } from 'node:fs';
import { join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { defineConfig, type Plugin } from 'vite';
import { apiProxyTo } from './api-proxy.js';
import { createFormsMiddleware } from './forms-middleware.js';

/**
 * ライブラリは、ビルドした dist ではなくソースを直接読み込む。
 * ライブラリをビルドしなくても作例を起動でき、ライブラリを直したときも画面にすぐ反映される。
 * 業務アプリでは、通常どおりパッケージ（dist）を使う。
 */
const librarySource = (path: string): string =>
  fileURLToPath(new URL(`../../../packages/${path}`, import.meta.url));

/** 帳票の置き場。サーバ（backend）も同じフォルダの帳票定義で PDF を作る。 */
const FORMS_DIRECTORY = fileURLToPath(new URL('../../../samples/', import.meta.url));

/** 帳票の置き場のうち、画面が読まないもの。公開する画面を大きくしないよう、ビルドでは写さない。 */
const NOT_SERVED = new Set(['previews', 'README.md']);

/** サーバ（backend）の場所。開発中は /api をここへ中継する。 */
const BACKEND = process.env['BUSINESS_APP_BACKEND'] ?? 'http://localhost:8080';

/**
 * 帳票の置き場（samples）を、画面から /forms/ で読めるようにする。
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
      server.middlewares.use('/forms', createFormsMiddleware(FORMS_DIRECTORY));
    },
    closeBundle() {
      cpSync(FORMS_DIRECTORY, join(outDirectory, 'forms'), {
        recursive: true,
        filter: (source) => !NOT_SERVED.has(relative(FORMS_DIRECTORY, source)),
      });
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
    proxy: { '/api': apiProxyTo(BACKEND) },
  },
  build: {
    // バーコード生成（bwip-js）が全種類の符号化を含むため、1ファイルが大きくなる。想定どおりなので警告の上限を上げる。
    chunkSizeWarningLimit: 1500,
  },
});
