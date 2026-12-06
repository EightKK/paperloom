import { fileURLToPath } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { defineConfig } from 'vite';
import { previewFiles } from './server/preview-files.js';

/**
 * 帳票プレビューの開発サーバ。scripts/form-preview.mjs から起動する。
 * ライブラリは作例アプリと同じく、ビルドした dist ではなくソースを直接読み込む。
 * ライブラリを直したときも、ビルドせずにプレビューへ反映されるようにするため。
 */
const librarySource = (path: string): string =>
  fileURLToPath(new URL(`../../packages/${path}`, import.meta.url));

/** 起動スクリプトがフォルダを指定しなかったときは、作例の帳票の置き場を見る。 */
const DEFAULT_FOLDER = fileURLToPath(
  new URL('../../examples/business-app/forms/', import.meta.url),
);

export default defineConfig({
  plugins: [vue(), previewFiles(process.env['PAPERLOOM_PREVIEW_ROOT'] ?? DEFAULT_FOLDER)],
  resolve: {
    alias: [
      { find: '@paperloom/vue/style.css', replacement: librarySource('vue/src/paperloom.css') },
      { find: /^@paperloom\/vue$/, replacement: librarySource('vue/src/index.ts') },
      { find: /^@paperloom\/core$/, replacement: librarySource('core/src/index.ts') },
    ],
  },
});
