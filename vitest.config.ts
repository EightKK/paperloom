import { fileURLToPath } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { defineConfig, type ViteUserConfig } from 'vitest/config';

// テストでは、ビルド前のソースを直接使う。ビルドを待たずにテストを回せるようにするため。
const alias = {
  // 前方一致で置き換わるので、長い名前を先に書く。
  '@paperloom/core/cli': fileURLToPath(
    new URL('./packages/core/src/cli/index.ts', import.meta.url),
  ),
  '@paperloom/core': fileURLToPath(new URL('./packages/core/src/index.ts', import.meta.url)),
  '@paperloom/vue': fileURLToPath(new URL('./packages/vue/src/index.ts', import.meta.url)),
  '@paperloom/testing': fileURLToPath(new URL('./packages/testing/src/index.ts', import.meta.url)),
};

// CI で、スキップされたテストの数を調べるために、結果をファイルにも書き出す。数えるためだけにテストを2回実行しないようにする。
const reportFile = process.env.PAPERLOOM_TEST_REPORT;
const reporters: ViteUserConfig['test'] =
  reportFile === undefined
    ? {}
    : { reporters: ['default', 'github-actions', ['json', { outputFile: reportFile }]] };

export default defineConfig({
  test: {
    ...reporters,
    projects: [
      {
        resolve: { alias },
        test: { name: 'core', root: 'packages/core', environment: 'node' },
      },
      {
        plugins: [vue()],
        resolve: { alias },
        test: { name: 'vue', root: 'packages/vue', environment: 'happy-dom' },
      },
      {
        resolve: { alias },
        test: { name: 'testing', root: 'packages/testing', environment: 'node' },
      },
      {
        plugins: [vue()],
        resolve: { alias },
        test: { name: 'cli', root: 'packages/cli', environment: 'node' },
      },
      {
        plugins: [vue()],
        resolve: { alias },
        test: { name: 'examples', root: 'examples/business-app/frontend', environment: 'node' },
      },
      {
        plugins: [vue()],
        resolve: { alias },
        test: { name: 'form-preview', root: 'tools/form-preview', environment: 'node' },
      },
      {
        resolve: { alias },
        test: { name: 'repo', root: '.', include: ['test/**/*.test.ts'], environment: 'node' },
      },
    ],
  },
});
