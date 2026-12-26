// 帳票を Java のライブラリ（packages/pdfbox）で PDF にする。compare-renderers と compare-definitions が使う。
import { spawnSync } from 'node:child_process';
import { access, readFile } from 'node:fs/promises';
import { delimiter, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { resolveArgumentPath } from './arguments.mjs';
import { commandFailureOf } from './command-failure.mjs';
import { pdfPageCount } from './page-diff.mjs';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));
const LIBRARY_DIRECTORY = join(ROOT, 'packages/pdfbox/');
/**
 * ライブラリを作り、クラスパスを書き出す Maven のコマンド。パスは引数に入れず、作業フォルダを packages/pdfbox にして
 * 出力先も相対パスにする（Maven はプロジェクトのフォルダから解決する）。Windows の mvn は mvn.cmd なのでシェル経由でしか
 * 起動できず、引数の配列をシェルに渡すと空白を含むパス（C:\Users\John Smith\...）が分かれ、Node.js 24 では DEP0190 の
 * 警告も出る。空白も記号もない1つの文字列にすれば、Windows と Mac・Linux のどちらのシェルでも同じに読まれる。
 */
const MAVEN_COMMAND =
  'mvn -q -B -DskipTests compile dependency:build-classpath -Dmdep.outputFile=target/classpath.txt';

/**
 * @typedef {object} JavaRendering Java で描くもの。パスはすべて絶対パス
 * @property {string} definition 帳票定義のファイル
 * @property {string} data 印字データのファイル
 * @property {string} file PDF を書き出すファイル
 * @property {string} fonts 書体（TTF）のフォルダ
 * @property {string} assets 画像の相対パスの起点
 * @property {string} [trace] 描画の記録（JSON。印字データの値を含む）を書き出すファイル。省略すると記録しない
 */

/**
 * Java が使う書体のフォルダ。--fonts の相対パスはコマンドを打った場所から、環境変数 PAPERLOOM_FONTS の相対パスは
 * 作業フォルダから読む。
 *
 * @param {string | undefined} option --fonts の値
 * @returns {string} 書体のフォルダ（絶対パス）。指定も環境変数もなければ、リポジトリの fonts
 * @example fontDirectoryOf(undefined) // '/repo/fonts'
 */
export function fontDirectoryOf(option) {
  return option === undefined
    ? resolve(process.env.PAPERLOOM_FONTS ?? join(ROOT, 'fonts'))
    : resolveArgumentPath(option);
}

/**
 * @param {string} fonts 書体のフォルダ
 * @throws {Error} フォルダがないとき
 * @example await requireFonts('/repo/fonts')
 */
export async function requireFonts(fonts) {
  await access(fonts).catch(() => {
    throw new Error(
      `書体のフォルダがありません：${fonts}（packages/pdfbox/scripts/download-fonts.sh で取得）`,
    );
  });
}

/**
 * ライブラリを作り、java コマンドのクラスパスを返す。
 *
 * @returns {Promise<string>} クラスパス
 * @throws {Error} mvn が失敗したとき
 * @example const classpath = await buildJavaLibrary()
 */
export async function buildJavaLibrary() {
  const classpathFile = join(LIBRARY_DIRECTORY, 'target/classpath.txt');
  const result = spawnSync(MAVEN_COMMAND, {
    cwd: LIBRARY_DIRECTORY,
    stdio: 'inherit',
    shell: true,
  });
  if (result.status !== 0) throw new Error('Java のライブラリを作れませんでした（mvn）');
  const dependencies = (await readFile(classpathFile, 'utf8')).trim();
  return [join(LIBRARY_DIRECTORY, 'target/classes'), dependencies].join(delimiter);
}

/**
 * 帳票を描く java コマンドの引数。
 *
 * @param {string} classpath java コマンドのクラスパス（buildJavaLibrary の結果）
 * @param {JavaRendering} rendering 描くもの
 * @returns {string[]} 引数
 * @example spawnSync('java', renderCommandArguments(classpath, rendering))
 */
export function renderCommandArguments(
  classpath,
  { definition, data, file, fonts, assets, trace },
) {
  return [
    '-Dfile.encoding=UTF-8',
    // 標準エラーは端末の文字コードで書かれるので、読む側の UTF-8 にそろえる（合わないと誤りの説明が読めない）。
    '-Dstderr.encoding=UTF-8',
    ...['-cp', classpath, 'dev.paperloom.pdf.RenderCommand'],
    ...[definition, data, file, '--fonts', fonts, '--assets', assets],
    ...(trace === undefined ? [] : ['--trace', trace, '--trace-values']),
  ];
}

/**
 * 帳票定義と印字データを Java で PDF にする。
 *
 * @param {string} classpath java コマンドのクラスパス（buildJavaLibrary の結果）
 * @param {JavaRendering} rendering 描くもの
 * @returns {number} ページ数
 * @throws {Error} java がない・帳票定義や印字データの誤りで描けないとき
 * @example renderInJava(classpath, { definition, data, file, fonts, assets }) // 3
 */
export function renderInJava(classpath, rendering) {
  const args = renderCommandArguments(classpath, rendering);
  const result = spawnSync('java', args, { encoding: 'utf8' });
  const failure = commandFailureOf(result);
  if (failure?.isMissing) {
    throw new Error('java を起動できません。Java をインストールし、PATH を確かめてください');
  }
  if (failure !== undefined) throw new Error(`Java で描けません：${failure.reason}`);
  return pdfPageCount(rendering.file);
}
