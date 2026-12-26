import { resolve } from 'node:path';
import type { Plugin } from 'vite';
import { createPreviewFiles } from '../../../packages/cli/src/lib/preview-files.mjs';

/**
 * 指定したフォルダを、Vite の開発サーバで動くプレビューの画面から読めるようにする。
 * 処理は、配布する CLI の preview と同じもの（packages/cli/src/lib/preview-files.mjs）を使う。
 */
export function previewFiles(rootDirectory: string): Plugin {
  const root = resolve(rootDirectory);
  return {
    name: 'paperloom-preview-files',
    configureServer(server) {
      const files = createPreviewFiles(root);
      server.middlewares.use(files.handle);
      server.watcher.add(root);
      for (const event of ['change', 'add', 'unlink'] as const) {
        server.watcher.on(event, files.notify);
      }
    },
  };
}
