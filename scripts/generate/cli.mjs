// 配布する CLI（packages/cli）の dist を作る。Paperloom 本体のないリポジトリで動かせるよう、core・testing と使っている
// ライブラリを1つのファイルにまとめ、帳票を描く画面・プレビューの画面・JSON Schema・書体の取得用のファイル・帳票作成の手順書（SKILL）も入れる。
// playwright-core だけは、まとめると動かない（自分のファイルを場所で探す）ので、利用側で npm の依存として入れる。
//
// Java のライブラリ（JAR）は Maven が必要なので、ここでは入れない。配布物を作る npm run pack:cli が入れる。
//
// 使い方：npm run build:cli（npm run build にも含まれる）
import { cp, mkdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { build } from 'vite';
import { thirdPartyNotices } from '../lib/third-party-notices.mjs';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));
const CLI = join(ROOT, 'packages/cli');
const DIST = join(CLI, 'dist');
const SKILL = 'skills/paperloom-form-authoring';

/** ビルドの順番に関係なく同じものができるよう、dist ではなくソースから作る。 */
const alias = [
  { find: '@paperloom/vue/style.css', replacement: join(ROOT, 'packages/vue/src/paperloom.css') },
  { find: /^@paperloom\/vue$/, replacement: join(ROOT, 'packages/vue/src/index.ts') },
  { find: /^@paperloom\/testing$/, replacement: join(ROOT, 'packages/testing/src/index.ts') },
  { find: /^@paperloom\/core\/cli$/, replacement: join(ROOT, 'packages/core/src/cli/index.ts') },
  { find: /^@paperloom\/core$/, replacement: join(ROOT, 'packages/core/src/index.ts') },
];

/**
 * @fontsource の CSS から woff を外す。woff2 を読めない古いブラウザ用で、CLI が使う Chrome では読まれないのに、
 * 配布物が約 38MB 大きくなる。
 *
 * @returns {import('vite').Plugin}
 */
function woff2Only() {
  return {
    name: 'paperloom-woff2-only',
    enforce: 'pre',
    transform(code, id) {
      if (!/@fontsource[\\/].+\.css$/.test(id)) return null;
      return code.replace(/,\s*url\([^)]+\.woff\)\s*format\(['"]woff['"]\)/g, '');
    },
  };
}

/**
 * まとめたモジュールの ID を集める。CSS や書体は、出力のチャンクの moduleIds に残らないことがあるため。
 *
 * @param {Set<string>} ids 集める先
 * @returns {import('vite').Plugin}
 */
function collectModules(ids) {
  return {
    name: 'paperloom-collect-modules',
    generateBundle() {
      for (const id of this.getModuleIds()) ids.add(id);
    },
  };
}

/** 帳票を描く画面（render.html）とプレビューの画面（preview.html）。書体のファイルは共通にする。 */
async function buildPages() {
  /** @type {Set<string>} */
  const ids = new Set();
  const web = join(DIST, 'web');
  const pages = {
    render: 'packages/cli/web/render.html',
    preview: 'tools/form-preview/index.html',
  };
  await build({
    configFile: false,
    root: ROOT,
    logLevel: 'warn',
    publicDir: false,
    plugins: [woff2Only(), vue(), collectModules(ids)],
    resolve: { alias },
    build: {
      outDir: web,
      emptyOutDir: true,
      // バーコード生成（bwip-js）が全種類の符号化を含むため、1ファイルが大きくなる（作例のアプリと同じ）。
      chunkSizeWarningLimit: 1500,
      rollupOptions: {
        input: { render: join(ROOT, pages.render), preview: join(ROOT, pages.preview) },
      },
    },
  });
  // Vite は HTML を元の場所と同じ階層に出す。サーバが場所を知らなくてよいよう、直下に移す。
  for (const [name, path] of Object.entries(pages)) {
    await rename(join(web, path), join(web, `${name}.html`));
  }
  await rm(join(web, 'packages'), { recursive: true });
  await rm(join(web, 'tools'), { recursive: true });
  await writeFile(join(web, 'THIRD-PARTY-NOTICES.txt'), await thirdPartyNotices([...ids]));
}

/** コマンド（paperloom.mjs）。 */
async function buildCommand() {
  /** @type {Set<string>} */
  const ids = new Set();
  const entry = join(CLI, 'src/paperloom.mjs');
  await build({
    configFile: false,
    root: CLI,
    logLevel: 'warn',
    plugins: [collectModules(ids)],
    resolve: { alias },
    ssr: { noExternal: true, external: ['playwright-core'], target: 'node' },
    build: {
      ssr: entry,
      outDir: DIST,
      emptyOutDir: false,
      target: 'node22',
      rollupOptions: { output: { format: 'es', entryFileNames: 'paperloom.mjs' } },
    },
  });
  const file = join(DIST, 'paperloom.mjs');
  const code = (await readFile(file, 'utf8')).replace(/^#!.*\n/, '');
  const notices = await thirdPartyNotices([...ids]);
  await writeFile(file, `#!/usr/bin/env node\n${code.trimEnd()}\n${notices}`, { mode: 0o755 });
}

await rm(DIST, { recursive: true, force: true });
await mkdir(DIST, { recursive: true });
await buildPages();
await buildCommand();
await cp(join(ROOT, 'schema'), join(DIST, 'schema'), { recursive: true });
// 手順書と CLI の版をそろえるため、一緒に配布する。
await cp(join(ROOT, '.claude', SKILL), join(DIST, SKILL), { recursive: true });
await mkdir(join(DIST, 'fonts'));
for (const name of ['download-fonts.sh', 'fonts.sha256']) {
  await cp(join(ROOT, 'packages/pdfbox/scripts', name), join(DIST, 'fonts', name));
}
console.log(`${DIST} を作りました`);
