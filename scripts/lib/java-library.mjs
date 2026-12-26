// リポジトリの Java のライブラリ（packages/pdfbox）を作り、確認のコマンドから使えるようにする。描く処理は
// packages/cli/src/lib/java-renderer.mjs にある（配布する CLI は、同梱した JAR を使うので、ここの Maven は使わない）。
import { spawnSync } from 'node:child_process';
import { readFile } from 'node:fs/promises';
import { delimiter, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { resolveArgumentPath } from '../../packages/cli/src/lib/arguments.mjs';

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
