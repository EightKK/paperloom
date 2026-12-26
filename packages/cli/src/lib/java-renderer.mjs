// 帳票を Java のライブラリ（packages/pdfbox）で PDF にする。
import { spawnSync } from 'node:child_process';
import { access } from 'node:fs/promises';
import { commandFailureOf } from './command-failure.mjs';
import { javaErrorsOf } from './issue-text.mjs';
import { pdfPageCount } from './page-diff.mjs';

/**
 * @typedef {object} JavaRendering Java で描くもの。パスはすべて絶対パス
 * @property {string} definition 帳票定義のファイル
 * @property {string} data 印字データのファイル
 * @property {string} file PDF を書き出すファイル
 * @property {string} fonts 書体（TTF）のフォルダ
 * @property {string} assets 画像の相対パスの起点
 * @property {number} [labelSkip] ラベル用紙の1枚目で飛ばす面の数
 * @property {string} [trace] 描画の記録（JSON。印字データの値を含む）を書き出すファイル。省略すると記録しない
 */

/**
 * @param {string} fonts 書体のフォルダ
 * @throws {Error} フォルダがないとき
 * @example await requireFonts('/repo/fonts')
 */
export async function requireFonts(fonts) {
  await access(fonts).catch(() => {
    throw new Error(`書体のフォルダがありません：${fonts}（download-fonts.sh で取得）`);
  });
}

/**
 * 帳票を描く java コマンドの引数。
 *
 * @param {string} classpath java コマンドのクラスパス
 * @param {JavaRendering} rendering 描くもの
 * @returns {string[]} 引数
 * @example spawnSync('java', renderCommandArguments(classpath, rendering))
 */
export function renderCommandArguments(
  classpath,
  { definition, data, file, fonts, assets, trace, labelSkip = 0 },
) {
  return [
    '-Dfile.encoding=UTF-8',
    // 標準エラーは端末の文字コードで書かれるので、読む側の UTF-8 にそろえる（合わないと誤りの説明が読めない）。
    '-Dstderr.encoding=UTF-8',
    ...['-cp', classpath, 'dev.paperloom.pdf.RenderCommand'],
    ...[definition, data, file, '--fonts', fonts, '--assets', assets],
    ...(labelSkip === 0 ? [] : ['--label-skip', String(labelSkip)]),
    ...(trace === undefined ? [] : ['--trace', trace, '--trace-values']),
  ];
}

/**
 * 帳票定義と印字データを Java で PDF にする。
 *
 * @param {string} classpath java コマンドのクラスパス
 * @param {JavaRendering} rendering 描くもの
 * @returns {{ pages: number, errors: string[] }} ページ数と、描けなかった部品などのエラー。エラーがあっても PDF はできる
 * @throws {Error} java がない・帳票定義や印字データの誤りで描けないとき
 * @example renderInJava(classpath, { definition, data, file, fonts, assets }) // { pages: 3, errors: [] }
 */
export function renderInJava(classpath, rendering) {
  const args = renderCommandArguments(classpath, rendering);
  const result = spawnSync('java', args, { encoding: 'utf8' });
  const failure = commandFailureOf(result);
  if (failure?.isMissing) {
    throw new Error('java を起動できません。Java をインストールし、PATH を確かめてください');
  }
  if (failure !== undefined) throw new Error(`Java で描けません：${failure.reason}`);
  return { pages: pdfPageCount(rendering.file), errors: javaErrorsOf(result.stderr) };
}
