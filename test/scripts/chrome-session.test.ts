import { spawnSync } from 'node:child_process';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';

/**
 * 確認用のスクリプト（render-check・print-check・compare-renderers）が、ビルドした画面を配信して Chrome で開く処理。
 * Chrome を起動できなかったときに静的サーバーだけが残ると、エラーを受け止めて終了コードを決めるスクリプト
 * （compare-renderers）は、いつまでも終わらなかった。
 */
const chromeModule = new URL('../../scripts/lib/chrome.mjs', import.meta.url).href;
/** 終わらないときに待つ時間。Chrome の起動の失敗は1秒ほどで分かる。 */
const EXIT_TIMEOUT_MS = 30_000;

describe('withAppInChrome', () => {
  let directory: string;

  beforeAll(async () => {
    directory = await mkdtemp(join(tmpdir(), 'paperloom-chrome-session-'));
  });

  afterAll(async () => {
    await rm(directory, { recursive: true, force: true });
  });

  it('Chrome を起動できなくても、サーバーを閉じてプロセスが終わる', () => {
    // compare-renderers と同じく、エラーを受け止めて終了コードだけを決める。
    const script = [
      `import { withAppInChrome } from ${JSON.stringify(chromeModule)};`,
      `await withAppInChrome(${JSON.stringify(directory)}, {}, async () => 'opened').then(`,
      `  (result) => console.log(result),`,
      `  (error) => { console.error(error.message); process.exitCode = 1; },`,
      `);`,
    ].join('\n');
    const result = spawnSync(process.execPath, ['--input-type=module', '-e', script], {
      encoding: 'utf8',
      timeout: EXIT_TIMEOUT_MS,
      env: { ...process.env, CHROME_PATH: join(directory, 'no-such-chrome.exe') },
      cwd: fileURLToPath(new URL('../..', import.meta.url)),
    });
    expect(result.error).toBeUndefined();
    expect(result.status).toBe(1);
    expect(result.stdout).not.toContain('opened');
    expect(result.stderr).toContain('no-such-chrome');
  });
});
