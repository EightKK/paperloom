import { fileURLToPath } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { defineConfig } from 'vite';

// ライブラリとしてビルドする。vue と @paperloom/core は利用側のものを使うため、同梱しない。
export default defineConfig({
  plugins: [vue()],
  build: {
    lib: {
      entry: fileURLToPath(new URL('./src/index.ts', import.meta.url)),
      formats: ['es'],
      fileName: 'index',
      cssFileName: 'paperloom',
    },
    rollupOptions: {
      external: ['vue', '@paperloom/core'],
    },
    sourcemap: true,
  },
});
