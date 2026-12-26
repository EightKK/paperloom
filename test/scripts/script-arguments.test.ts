import { spawnSync } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterAll, describe, expect, it } from 'vitest';

/**
 * 確認用のスクリプトの引数の誤りを、何もせずに使い方の誤り（終了コード 2）にすることを確かめる。
 * 以前は、知らないオプションをファイルとして扱い（render-check の --expect-page の書き間違いで、ページ数の確認を
 * 黙って飛ばしていた）、多すぎる引数を捨てていた。どれも Chrome・Maven・サーバーを起動する前に終わる。
 */
const ROOT = fileURLToPath(new URL('../..', import.meta.url));
const DEFINITION = join(ROOT, 'samples/definitions/bin-labels-v1.json');
const DATA = join(ROOT, 'samples/data/bin-labels.json');
/**
 * スクリプトを動かす作業フォルダ。引数の読み方が壊れて描画まで進むと、render-check は出力先（--out の値がなければ
 * 作業フォルダ）の下のフォルダを消して作り直す。リポジトリの中に binLabels-v1 のようなフォルダを作らないよう、
 * 空の一時フォルダで動かす。
 */
const WORK_DIRECTORY = mkdtempSync(join(tmpdir(), 'paperloom-script-arguments-'));

afterAll(() => {
  rmSync(WORK_DIRECTORY, { recursive: true, force: true });
});
/** 誤って起動まで進んだときに待つ時間。引数の誤りは起動の前に分かる。 */
const TIMEOUT_MS = 20_000;

function run(script: string, ...args: string[]) {
  const result = spawnSync(process.execPath, [join(ROOT, 'scripts/check', script), ...args], {
    cwd: WORK_DIRECTORY,
    encoding: 'utf8',
    timeout: TIMEOUT_MS,
    // 引数の誤りを見逃して Chrome まで進んでも、すぐ失敗するようにする。
    env: { ...process.env, CHROME_PATH: 'no-such-chrome', INIT_CWD: WORK_DIRECTORY },
  });
  return { status: result.status, stderr: result.stderr, error: result.error };
}

describe('render-check の引数', () => {
  it.each([
    ['書き間違えたオプション', [DEFINITION, '--expect-page', '2'], '--expect-page'],
    ['多すぎるファイル', [DEFINITION, DATA, DATA], DATA],
    ['数でないページ数', [DEFINITION, '--expect-pages', 'two'], '--expect-pages'],
    ['0 ページ', [DEFINITION, '--expect-pages', '0'], '--expect-pages'],
    ['値のないオプション', [DEFINITION, '--out'], '--out'],
    ['帳票定義なし', ['--json'], '使い方'],
  ])('%s は使い方の誤りにする', (_, args, message) => {
    const result = run('render-check.mjs', ...args);
    expect(result.error).toBeUndefined();
    expect(result.status).toBe(2);
    expect(result.stderr).toContain(message);
    expect(result.stderr).toContain('使い方');
  });
});

describe('form-preview の引数', () => {
  it.each([
    ['知らないオプション', ['--no-opne'], '--no-opne'],
    ['ないフォルダ', ['examples/business-app/form'], 'examples'],
    ['フォルダでなくファイル', [DEFINITION], 'bin-labels-v1.json'],
    ['フォルダが2つ', ['examples', 'examples'], 'examples'],
    ['数でないポート', ['--port', 'abc'], '--port'],
  ])('%s は使い方の誤りにする', (_, args, message) => {
    const result = run('form-preview.mjs', ...args);
    expect(result.error).toBeUndefined();
    expect(result.status).toBe(2);
    expect(result.stderr).toContain(message);
  });
});

describe('compare-renderers の引数', () => {
  it.each([
    ['知らないオプション', ['--onyl', 'itemLabel'], '--onyl'],
    ['数でない上限', ['--threshold', 'abc'], '--threshold'],
    ['余分な引数', ['itemLabel'], 'itemLabel'],
  ])('%s は使い方の誤りにする', (_, args, message) => {
    const result = run('compare-renderers.mjs', ...args);
    expect(result.error).toBeUndefined();
    expect(result.status).toBe(2);
    expect(result.stderr).toContain(message);
  });

  it('--only が帳票の一覧の帳票に合わなければ、Java のライブラリを作る前に失敗にする', () => {
    const result = run('compare-renderers.mjs', '--only', 'item-label-v2.json');
    expect(result.error).toBeUndefined();
    expect(result.status).toBe(1);
    expect(result.stderr).toContain('item-label-v2.json');
    expect(result.stderr).toContain('itemLabel');
  });
});

describe('compare-definitions の引数', () => {
  it.each([
    ['印字データなし', [DEFINITION, DEFINITION], '印字データ'],
    ['多すぎるファイル', [DEFINITION, DEFINITION, DATA, DATA], DATA],
    ['知らないオプション', [DEFINITION, DEFINITION, DATA, '--threshold', '1'], '--threshold'],
    ['範囲の外の解像度', [DEFINITION, DEFINITION, DATA, '--dpi', '10'], '--dpi'],
  ])('%s は使い方の誤りにする', (_, args, message) => {
    const result = run('compare-definitions.mjs', ...args);
    expect(result.error).toBeUndefined();
    expect(result.status).toBe(2);
    expect(result.stderr).toContain(message);
    expect(result.stderr).toContain('使い方');
  });
});

describe('print-check の引数', () => {
  // 帳票を選ぶオプションはない。compare-renderers のつもりで --only を付けると、以前は黙って全部を描いていた。
  it.each([
    ['ないオプション', ['--only', 'deliveryNote'], '--only'],
    ['余分な引数', ['deliveryNote'], 'deliveryNote'],
  ])('%s は使い方の誤りにする', (_, args, message) => {
    const result = run('print-check.mjs', ...args);
    expect(result.error).toBeUndefined();
    expect(result.status).toBe(2);
    expect(result.stderr).toContain(message);
    expect(result.stderr).toContain('使い方');
  });
});
