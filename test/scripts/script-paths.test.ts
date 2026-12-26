import { spawnSync } from 'node:child_process';
import { access, copyFile, mkdir, mkdtemp, rm } from 'node:fs/promises';
import { join, resolve } from 'node:path';
import { tmpdir } from 'node:os';
import { fileURLToPath } from 'node:url';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { resolveArgumentPath } from '../../packages/cli/src/lib/arguments.mjs';
import { isAppBuilt } from '../../scripts/lib/sample-app.mjs';

/**
 * 確認用のスクリプト（render-check・compare-renderers・form-preview）が、引数の相対パスを、コマンドを打った場所から
 * 読むことを確かめる。npm run は作業フォルダをリポジトリ直下に変えるので、以前の render-check と compare-renderers は
 * 下のフォルダで打った相対パスを、リポジトリ直下からのパスとして読んでいた（form-preview だけが INIT_CWD を見ていた）。
 */
const ROOT = fileURLToPath(new URL('../..', import.meta.url));
const DEFINITION = join(ROOT, 'samples/definitions/bin-labels-v1.json');
/** 誤って描画まで進んだときに待つ時間。Chrome の起動の失敗は数秒で分かる。 */
const TIMEOUT_MS = 30_000;

describe('resolveArgumentPath', () => {
  const typedAt = resolve('work', 'forms');
  const workingDirectory = resolve('repo');

  it('相対パスは、コマンドを打った場所（INIT_CWD）から読む', () => {
    expect(resolveArgumentPath('a.json', { INIT_CWD: typedAt }, workingDirectory)).toBe(
      join(typedAt, 'a.json'),
    );
    expect(resolveArgumentPath('../b.json', { INIT_CWD: typedAt }, workingDirectory)).toBe(
      resolve(typedAt, '..', 'b.json'),
    );
  });

  it('INIT_CWD がなければ（node で直接動かしたとき）、作業フォルダから読む', () => {
    expect(resolveArgumentPath('a.json', {}, workingDirectory)).toBe(
      join(workingDirectory, 'a.json'),
    );
  });

  it('絶対パスはそのまま使う', () => {
    expect(resolveArgumentPath(DEFINITION, { INIT_CWD: typedAt }, workingDirectory)).toBe(
      DEFINITION,
    );
  });
});

/**
 * スクリプトを、作業フォルダと INIT_CWD を別の場所にして動かす（npm run で、下のフォルダから打ったときと同じ）。
 * どちらの確かめ方も、ビルドした画面がないと引数を読んだ直後に終わるので、ビルドしてあるときだけ確かめる。
 */
describe.skipIf(!(await isAppBuilt()))('スクリプトの相対パス', () => {
  let typedAt: string;
  let workingDirectory: string;

  beforeAll(async () => {
    typedAt = await mkdtemp(join(tmpdir(), 'paperloom-typed-at-'));
    workingDirectory = await mkdtemp(join(tmpdir(), 'paperloom-working-'));
    await mkdir(join(typedAt, 'forms'));
    await copyFile(DEFINITION, join(typedAt, 'forms', 'label.json'));
  });

  afterAll(async () => {
    await rm(typedAt, { recursive: true, force: true });
    await rm(workingDirectory, { recursive: true, force: true });
  });

  function run(script: string, ...args: string[]) {
    const result = spawnSync(process.execPath, [join(ROOT, 'scripts/check', script), ...args], {
      cwd: workingDirectory,
      encoding: 'utf8',
      timeout: TIMEOUT_MS,
      // 描画まで進んでも、Chrome の起動ですぐ失敗するようにする。
      env: { ...process.env, CHROME_PATH: 'no-such-chrome', INIT_CWD: typedAt },
    });
    return { status: result.status, stderr: result.stderr, error: result.error };
  }

  it('render-check は、帳票定義と出力先（--out）を、打った場所から読む', async () => {
    const result = run('render-check.mjs', join('forms', 'label.json'), '--out', 'out');
    expect(result.error).toBeUndefined();
    // 帳票定義を読み、出力先のフォルダを作ってから、Chrome の起動で失敗する。
    expect(result.stderr).toContain('no-such-chrome');
    expect(result.status).toBe(1);
    await expect(access(join(typedAt, 'out', 'binLabels-v1'))).resolves.toBeUndefined();
    await expect(access(join(workingDirectory, 'out'))).rejects.toThrow();
  });

  it('compare-renderers は、書体のフォルダ（--fonts）を、打った場所から読む', () => {
    const result = run('compare-renderers.mjs', '--fonts', 'no-such-fonts', '--only', 'binLabels');
    expect(result.error).toBeUndefined();
    expect(result.status).toBe(1);
    expect(result.stderr).toContain(join(typedAt, 'no-such-fonts'));
  });
});
