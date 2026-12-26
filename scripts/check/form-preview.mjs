// 帳票定義を、業務アプリを起動せずにブラウザで描画して確かめるツール（tools/form-preview）を起動する。
// 指定したフォルダの帳票定義を一覧にし、複数を並べて表示する。ファイルを保存すると描き直す。
//
// 使い方：npm run form-preview -- [フォルダ] [--port <番号>] [--no-open]
//   フォルダ    帳票定義・印字データ・画像の置き場（既定：samples）。
//               相対パスは、コマンドを打った場所から読む（npm run が作業フォルダを変えても同じ）
//   --port      開発サーバのポート（既定：5180。使用中なら次の空きを使う）
//   --no-open   ブラウザを開かない
// 終了コード：引数の誤り（知らないオプション・ないフォルダなど）は 2
import { statSync } from 'node:fs';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createServer } from 'vite';
import {
  numberOption,
  parseCommandArguments,
  resolveArgumentPath,
  runCommand,
  UsageError,
} from '../../packages/cli/src/lib/arguments.mjs';
import { findCatalogDirectory } from '../../packages/cli/src/lib/catalog-directory.mjs';

const TOOL_DIRECTORY = fileURLToPath(new URL('../../tools/form-preview/', import.meta.url));
const DEFAULT_FOLDER = fileURLToPath(new URL('../../samples/', import.meta.url));
/** 作例アプリ（Vite の既定 5173）と同時に起動できるよう、別の番号にする。 */
const DEFAULT_PORT = 5180;
/** TCP のポート番号の上限。 */
const MAX_PORT = 65535;
const USAGE = '使い方：npm run form-preview -- [フォルダ] [--port <番号>] [--no-open]';

/**
 * @param {readonly string[]} argv process.argv.slice(2)
 * @returns {{ folder: string, port: number, open: boolean }} 開くフォルダ（絶対パス）・ポート・ブラウザを開くか
 * @throws {UsageError} 知らないオプション・多すぎる引数・ないフォルダ・数でないポートのとき
 */
function parseArguments(argv) {
  const { values, positionals } = parseCommandArguments(
    argv,
    { port: { type: 'string' }, 'no-open': { type: 'boolean' } },
    1,
  );
  const folder =
    positionals[0] === undefined ? DEFAULT_FOLDER : resolveArgumentPath(positionals[0]);
  // ないフォルダを開くと、空の一覧が出るだけで、書き間違いに気づけないため。
  if (statSync(folder, { throwIfNoEntry: false })?.isDirectory() !== true) {
    throw new UsageError(`フォルダがありません：${folder}`);
  }
  const port = numberOption(values.port, '--port', { integer: true, min: 1, max: MAX_PORT });
  return { folder, port: port ?? DEFAULT_PORT, open: values['no-open'] !== true };
}

/**
 * プレビューは開いたフォルダの外のファイルを返さないので、カタログのあるフォルダの下を開くと、
 * カタログに書いた印字データと、カタログのフォルダを起点にした画像が使えない。そのことを知らせる。
 *
 * @param {string} folder 開くフォルダ
 */
function warnIfBelowCatalog(folder) {
  const catalogFolder = findCatalogDirectory(folder);
  if (catalogFolder !== undefined && catalogFolder !== folder) {
    console.warn(
      `注意：catalog.json は上のフォルダ ${catalogFolder} にあります。開いたフォルダの外のファイルは読まないので、` +
        'カタログの印字データと、カタログのフォルダを起点にした画像は使えません。使うときはそのフォルダを開いてください',
    );
  }
}

await runCommand(USAGE, async () => {
  const options = parseArguments(process.argv.slice(2));
  warnIfBelowCatalog(options.folder);
  // vite.config.ts はこの値で見るフォルダを決める。
  process.env.PAPERLOOM_PREVIEW_ROOT = options.folder;
  const server = await createServer({
    root: TOOL_DIRECTORY,
    configFile: resolve(TOOL_DIRECTORY, 'vite.config.ts'),
    server: { port: options.port, open: options.open },
  });
  await server.listen();
  console.log(`帳票プレビュー：${options.folder} を表示しています（終了は Ctrl+C）`);
  server.printUrls();
});
