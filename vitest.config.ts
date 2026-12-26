import { fileURLToPath } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { defineConfig } from 'vitest/config';

// テストでは、ビルド前のソースを直接使う。ビルドを待たずにテストを回せるようにするため。
const alias = {
  '@paperloom/core': fileURLToPath(new URL('./packages/core/src/index.ts', import.meta.url)),
  '@paperloom/vue': fileURLToPath(new URL('./packages/vue/src/index.ts', import.meta.url)),
  '@paperloom/testing': fileURLToPath(new URL('./packages/testing/src/index.ts', import.meta.url)),
};

export default defineConfig({
  test: {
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
