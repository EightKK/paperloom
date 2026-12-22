import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { ESLint } from 'eslint';
import { beforeAll, describe, expect, it } from 'vitest';

/**
 * 開発標準（3章・5章・11章）が「eslint.config.js で強制する」と書いている決まりが、実際に検査されることを確かめる。
 * 以前は、node: を付けない Node.js の組み込みモジュール（fs など）と Node.js のグローバル（process など）を core で使えた。
 * また innerHTML や export { x as default } を検査しておらず、関数の長さの警告ではコマンドが失敗しなかった。
 */
const ROOT = fileURLToPath(new URL('../..', import.meta.url));
/** ESLint の設定（typescript-eslint・vue）の読み込みに時間がかかる。 */
const LOAD_TIMEOUT_MS = 60_000;

let eslint: ESLint;

beforeAll(async () => {
  eslint = new ESLint({ cwd: ROOT });
  // 1回読んでおき、それぞれのテストの時間に設定の読み込みを含めない。
  await eslint.lintText('export const a = 1;\n', { filePath: 'packages/core/src/probe.ts' });
}, LOAD_TIMEOUT_MS);

/** 検査で見つかったエラーの規則の名前。 */
async function errorsOf(filePath: string, code: string): Promise<(string | null)[]> {
  const [result] = await eslint.lintText(code, { filePath });
  return (result?.messages ?? [])
    .filter((message) => message.severity === 2)
    .map((message) => message.ruleId);
}

describe('core は Node.js を使わない（開発標準 2章・3章）', () => {
  const core = 'packages/core/src/values/probe.ts';

  it.each([
    "import { readFileSync } from 'fs';",
    "import { readFileSync } from 'node:fs';",
    "import { readFile } from 'fs/promises';",
    "import { join } from 'path';",
    "import { fileURLToPath } from 'url';",
    "import { spawnSync } from 'child_process';",
    "import type { Stats } from 'fs';",
    "export { join } from 'path';",
  ])('組み込みモジュールを読み込まない：%s', async (line) => {
    expect(await errorsOf(core, `${line}\nexport const a = 1;\n`)).toContain(
      'no-restricted-imports',
    );
  });

  it.each([
    "export const env = process.env['X'];",
    "export const bytes = Buffer.from('a');",
    'export const here = __dirname;',
    "export const loaded: unknown = require('x');",
  ])('Node.js のグローバルを使わない：%s', async (line) => {
    expect(await errorsOf(core, `${line}\n`)).toContain('no-restricted-globals');
  });

  it('自分のモジュールの名前（path など）を含む相対パスは読み込める', async () => {
    expect(
      await errorsOf(core, "import { a } from '../path/url.js';\nexport const b = a;\n"),
    ).toEqual([]);
  });

  it('コマンド（src/cli）は Node.js を使ってよい', async () => {
    const code =
      "import { readFileSync } from 'fs';\nexport const a = readFileSync(process.argv[2] ?? '');\n";
    expect(await errorsOf('packages/core/src/cli/probe.ts', code)).toEqual([]);
  });
});

describe('HTML を文字列から作らない（開発標準 11章）', () => {
  const source = 'packages/vue/src/probe.ts';

  it.each([
    "export function f(el: HTMLElement): void {\n  el.innerHTML = '<b>x</b>';\n}\n",
    "export function f(el: HTMLElement): void {\n  el.outerHTML = '<b>x</b>';\n}\n",
    "export function f(el: HTMLElement): void {\n  el['innerHTML'] = '<b>x</b>';\n}\n",
    "export function f(el: HTMLElement): void {\n  el.insertAdjacentHTML('beforeend', '<b>x</b>');\n}\n",
    "export function f(): void {\n  document.write('<b>x</b>');\n}\n",
  ])('ソースでは使わない：%s', async (code) => {
    expect(await errorsOf(source, code)).toContain('no-restricted-properties');
  });

  it('Vue の単一ファイルコンポーネントでも使わない', async () => {
    const code = `<script setup lang="ts">\nfunction f(el: HTMLElement): void {\n  el.innerHTML = '<b>x</b>';\n}\ndefineExpose({ f });\n</script>\n\n<template>\n  <p>x</p>\n</template>\n`;
    expect(await errorsOf('packages/vue/src/components/Probe.vue', code)).toContain(
      'no-restricted-properties',
    );
  });

  it.each([
    'export const run = (code: string): unknown => eval(code);\n',
    'export const make = (code: string): unknown => new Function(code);\n',
  ])('eval と new Function を使わない：%s', async (code) => {
    expect(await errorsOf(source, code)).not.toEqual([]);
  });

  it('テストでは、画面の部品を組み立てるために innerHTML を使ってよい', async () => {
    const code = "export function f(el: HTMLElement): void {\n  el.innerHTML = '<b>x</b>';\n}\n";
    expect(await errorsOf('packages/vue/test/probe.test.ts', code)).toEqual([]);
  });
});

describe('既定のエクスポートを使わない（開発標準 5章）', () => {
  const source = 'packages/core/src/values/probe.ts';

  it.each([
    'const x = 1;\nexport default x;\n',
    'const x = 1;\nexport { x as default };\n',
    "export { default } from './a.js';\n",
    "export { a as default } from './a.js';\n",
    "export * as default from './a.js';\n",
  ])('使わない：%s', async (code) => {
    expect(await errorsOf(source, code)).not.toEqual([]);
  });

  it('Vue の単一ファイルコンポーネントと設定のファイルでは使ってよい', async () => {
    expect(await errorsOf('vite.config.ts', 'const x = {};\nexport default x;\n')).toEqual([]);
    expect(
      await errorsOf(
        'tools/form-preview/vite.config.ts',
        'const x = {};\nexport { x as default };\n',
      ),
    ).toEqual([]);
  });
});

describe('npm run lint', () => {
  it('警告（関数・ファイルの長さ）も失敗にする', async () => {
    const pkg = JSON.parse(await readFile(new URL('../../package.json', import.meta.url), 'utf8'));
    expect(pkg.scripts.lint).toMatch(/--max-warnings[ =]0\b/);
  });
});
