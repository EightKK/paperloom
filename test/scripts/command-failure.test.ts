import { spawnSync } from 'node:child_process';
import { describe, expect, it } from 'vitest';
import { commandFailureOf } from '../../scripts/lib/command-failure.mjs';

/**
 * 確認用のスクリプトが動かすコマンド（java・pdftoppm など）の失敗。コマンドがないことと、動いて失敗したことを
 * 分けて知らせる。以前は、java がないと undefined を読む例外になり、pdftoppm の失敗も「ない」と知らせていた。
 */
const node = (script: string) => spawnSync(process.execPath, ['-e', script], { encoding: 'utf8' });

describe('コマンドの失敗の理由', () => {
  it('成功したら undefined', () => {
    expect(commandFailureOf(node(''))).toBeUndefined();
  });

  it('コマンドがなければ、ないことが分かる', () => {
    const result = spawnSync('paperloom-no-such-command', [], { encoding: 'utf8' });
    expect(commandFailureOf(result)).toMatchObject({ isMissing: true });
  });

  it('動いて失敗したら、コマンドが出した誤りを理由にする', () => {
    const result = node('console.error("壊れた PDF です"); process.exit(3)');
    expect(commandFailureOf(result)).toEqual({ isMissing: false, reason: '壊れた PDF です' });
  });

  it('文字に直していない結果（Buffer）も読む', () => {
    const result = spawnSync(process.execPath, ['-e', 'console.error("broken"); process.exit(3)']);
    expect(commandFailureOf(result)).toEqual({ isMissing: false, reason: 'broken' });
  });

  it('何も出さずに失敗したら、終了コードを理由にする', () => {
    expect(commandFailureOf(node('process.exit(3)'))).toEqual({
      isMissing: false,
      reason: '終了コード 3',
    });
  });
});
