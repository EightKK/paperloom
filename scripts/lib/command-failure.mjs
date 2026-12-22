// 外のコマンド（java・pdftoppm など）を動かした結果から、失敗の理由を読む。
// コマンドを起動できなかったときの spawnSync は、status が null、stderr も null か undefined になる。スクリプトごとに
// 読むと、stderr がある前提で読んで別の例外にしたり、動いて失敗したのに「コマンドがない」と知らせたりするため。

/**
 * @typedef {object} CommandFailure 失敗の理由
 * @property {boolean} isMissing コマンドが見つからなかったか（インストールしていない・PATH にない）
 * @property {string} reason 理由。コマンドが出した誤り、なければ終了コード
 */

/**
 * @param {import('node:child_process').SpawnSyncReturns<string | Buffer>} result spawnSync の結果
 * @returns {CommandFailure | undefined} 失敗の理由。成功していれば undefined
 * @example commandFailureOf(spawnSync('java', ['-version'], { encoding: 'utf8' }))
 */
export function commandFailureOf(result) {
  if (result.error !== undefined) {
    const { code } = /** @type {NodeJS.ErrnoException} */ (result.error);
    return { isMissing: code === 'ENOENT', reason: result.error.message };
  }
  if (result.status === 0) return undefined;
  const output = String(result.stderr ?? '').trim();
  return {
    isMissing: false,
    reason: output || `終了コード ${result.status ?? `なし（${result.signal}）`}`,
  };
}
