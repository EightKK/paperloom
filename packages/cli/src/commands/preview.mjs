// 帳票プレビュー。帳票定義のフォルダを開き、保存するたびに描き直す画面を配信する。
import { stat } from 'node:fs/promises';
import { loadSettings } from '../config.mjs';
import { DependencyError, SettingsError } from '../errors.mjs';
import { numberOption, parseCommandArguments, resolveArgumentPath } from '../lib/arguments.mjs';
import { startPreviewServer } from '../preview-server.mjs';
import { TOOL, WEB_DIRECTORY } from '../tool.mjs';

/** 作例アプリ（Vite の既定 5173）と同時に起動できるよう、別の番号にする。 */
const DEFAULT_PORT = 5180;
/** TCP のポート番号の上限。 */
const MAX_PORT = 65535;

/** @type {import('../main.mjs').Command} */
export const preview = {
  usage: 'paperloom preview [<フォルダ>] [--config <設定ファイル>] [--port <番号>]',
  async run(argv, { print }) {
    const options = /** @type {const} */ ({ config: { type: 'string' }, port: { type: 'string' } });
    const { values, positionals } = parseCommandArguments(argv, options, 1);
    const port = numberOption(values.port, '--port', { integer: true, min: 1, max: MAX_PORT });
    const folder =
      positionals[0] === undefined
        ? (await loadSettings(values)).formsDirectory
        : resolveArgumentPath(positionals[0]);
    if (!(await stat(folder).catch(() => undefined))?.isDirectory()) {
      throw new SettingsError(`フォルダがありません：${folder}`);
    }
    if ((await stat(WEB_DIRECTORY).catch(() => undefined)) === undefined) {
      throw new DependencyError(
        `プレビューの画面がありません。${TOOL.name} をインストールし直してください`,
        [],
      );
    }
    const { url } = await startPreviewServer(folder, port ?? DEFAULT_PORT);
    print(`帳票プレビュー：${folder} を表示しています（終了は Ctrl+C）`);
    print(url);
    return undefined;
  },
};
