// CLI の終了コードを決める例外。0 は合格、1 は帳票か期待値の不適合（例外にせず、結果として返す）。
import { UsageError } from './lib/arguments.mjs';

/** 終了コード。スクリプトや CI が見分けるので、変えるときは互換性を壊す変更として扱う。 */
export const EXIT_CODES = Object.freeze({ ok: 0, failed: 1, usage: 2, dependency: 3 });

/** 設定ファイルや帳票の一覧の誤り。使い方は出さずに、説明だけを出す（終了コード 2）。 */
export class SettingsError extends UsageError {}

/** Chrome・Java・書体などが足りず、検査を実行できない（終了コード 3）。 */
export class DependencyError extends Error {
  /**
   * @param {string} message 説明
   * @param {readonly import('./environment.mjs').EnvironmentCheck[]} checks 足りないもの
   */
  constructor(message, checks) {
    super(message);
    this.checks = checks;
  }
}
