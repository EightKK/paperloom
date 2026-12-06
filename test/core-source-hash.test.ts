import { mkdir, mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
// @ts-expect-error 型定義のないスクリプト（scripts/lib）を読み込む
import { coreSourceHash } from '../scripts/lib/core-source-hash.mjs';

/**
 * SKILL に同梱した検証スクリプトが古いかを見分けるハッシュ（test/skill.test.ts が使う）。
 * 検証スクリプトには core のソースと、core が使うライブラリ（zod・bwip-js）が入るので、どれが変わっても値が変わる。
 * 以前は bwip-js の版を含めておらず、bwip-js を上げても古い検証スクリプトのままだと気づけなかった。
 */
describe('coreSourceHash', () => {
  let root: string;

  async function write(path: string, content: unknown): Promise<void> {
    const file = join(root, path);
    await mkdir(dirname(file), { recursive: true });
    await writeFile(file, typeof content === 'string' ? content : JSON.stringify(content));
  }

  beforeEach(async () => {
    root = await mkdtemp(join(tmpdir(), 'paperloom-hash-'));
    await write('packages/core/package.json', {
      dependencies: { 'bwip-js': '^4.0.0', zod: '^4.0.0' },
    });
    await write('packages/core/src/index.ts', 'export const a = 1;\n');
    await write('node_modules/zod/package.json', { version: '4.1.0' });
    await write('node_modules/bwip-js/package.json', { version: '4.11.4' });
  });

  afterEach(async () => {
    await rm(root, { recursive: true, force: true });
  });

  it('bwip-js の版が変わると変わる', async () => {
    const before: string = await coreSourceHash(root);
    await write('node_modules/bwip-js/package.json', { version: '4.12.0' });
    expect(await coreSourceHash(root)).not.toBe(before);
  });

  it('zod の版と core のソースが変わると変わる', async () => {
    const before: string = await coreSourceHash(root);
    await write('node_modules/zod/package.json', { version: '4.2.0' });
    const afterZod: string = await coreSourceHash(root);
    expect(afterZod).not.toBe(before);
    await write('packages/core/src/index.ts', 'export const a = 2;\n');
    expect(await coreSourceHash(root)).not.toBe(afterZod);
  });

  it('core の下に入った版を、リポジトリ直下のものより先に使う（npm が版の違う依存を置く場所）', async () => {
    const before: string = await coreSourceHash(root);
    await write('packages/core/node_modules/bwip-js/package.json', { version: '5.0.0' });
    expect(await coreSourceHash(root)).not.toBe(before);
  });

  it('改行が CRLF でも LF でも同じ値になる（Windows で取り出しても古いと判定しない）', async () => {
    const lf: string = await coreSourceHash(root);
    await write('packages/core/src/index.ts', 'export const a = 1;\r\n');
    expect(await coreSourceHash(root)).toBe(lf);
  });
});
