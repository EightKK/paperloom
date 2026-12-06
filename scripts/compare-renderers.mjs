// 同じ帳票定義と印字データを、ブラウザ（@paperloom/vue を Chrome で印刷）と Java（packages/pdfbox）で
// PDF にして、ページ数と見た目を突き合わせる。2つの描き方が同じ結果になることの確認（開発標準 13章）。
//
// 使い方：npm run build && npm run compare-renderers -- [オプション]
//   --fonts <フォルダ>     Java が使う書体（TTF）。既定は環境変数 PAPERLOOM_FONTS、なければ fonts
//   --only <帳票の id>     その帳票（の、すべての版）だけを確かめる（何度でも指定できる）。帳票の一覧にない id や、
//                         試し刷りのデータのない帳票を指定したら、何も比べずに失敗にする
//   --threshold <%>       ページごとの違う画素の割合の上限（既定 1）。超えたら失敗にする。
//                         書体の描き方やバーコードの細い線の違いは、ぼかしてから数えるので含まない
//   --out <フォルダ>       出力先（既定：output/compare-renderers）。両方の PDF と結果の JSON を出す
// 前もって必要なもの：Java 21 と Maven（ライブラリを作る）、Chrome、poppler の pdftoppm と pdfinfo
// 対象：帳票の一覧（examples/business-app/forms/catalog.json）の、試し刷りのデータがある帳票の、すべての版と
//       データの組（業務で使う版だけでなく、SKILL の手順で作った新しい版も比べるため）
// 終了コード：ページ数の違い・見た目の違いが上限を超えた・描けなかったもの・比べる組がないときは 1。
//             引数の誤り（知らないオプションなど）は 2
import { spawnSync } from 'node:child_process';
import { access, mkdir, readFile, writeFile } from 'node:fs/promises';
import { delimiter, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { numberOption, parseCommandArguments, UsageError } from './lib/arguments.mjs';
import { withAppInChrome } from './lib/chrome.mjs';
import { listCompareCases } from './lib/compare-cases.mjs';
import { comparePdfPages, hasPdftoppm, pdfPageCount } from './lib/page-diff.mjs';

const ROOT = fileURLToPath(new URL('../', import.meta.url));
const APP_DIRECTORY = join(ROOT, 'examples/business-app/frontend/dist/');
const FORMS_DIRECTORY = join(ROOT, 'examples/business-app/forms/');
const LIBRARY_DIRECTORY = join(ROOT, 'packages/pdfbox/');
/** 引数の誤りのときに出す使い方。 */
const USAGE =
  '使い方：npm run compare-renderers -- [--fonts <フォルダ>] [--only <帳票の id>]... [--threshold <%>] [--out <フォルダ>]';
/**
 * ライブラリを作り、クラスパスを書き出す Maven のコマンド。パスは引数に入れず、作業フォルダを packages/pdfbox にして
 * 出力先も相対パスにする（Maven はプロジェクトのフォルダから解決する）。Windows の mvn は mvn.cmd なのでシェル経由でしか
 * 起動できず、引数の配列をシェルに渡すと空白を含むパス（C:\Users\John Smith\...）が分かれ、Node.js 24 では DEP0190 の
 * 警告も出る。空白も記号もない1つの文字列にすれば、Windows と Mac・Linux のどちらのシェルでも同じに読まれる。
 */
const MAVEN_COMMAND =
  'mvn -q -B -DskipTests compile dependency:build-classpath -Dmdep.outputFile=target/classpath.txt';

/** @throws {UsageError} 知らないオプション・値のないオプション・余分な引数・数でない上限のとき */
function parseArguments(argv) {
  const { values } = parseCommandArguments(
    argv,
    {
      fonts: { type: 'string' },
      only: { type: 'string', multiple: true },
      threshold: { type: 'string' },
      out: { type: 'string' },
    },
    0,
  );
  return {
    fonts: resolve(values.fonts ?? process.env.PAPERLOOM_FONTS ?? join(ROOT, 'fonts')),
    only: values.only ?? [],
    threshold: numberOption(values.threshold, '--threshold', { min: 0, max: 100 }) ?? 1,
    out: values.out === undefined ? join(ROOT, 'output/compare-renderers') : resolve(values.out),
  };
}

/** ライブラリを作り、java コマンドのクラスパスを返す。 */
async function buildLibrary() {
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

/** 帳票の一覧の、試し刷りのデータがある帳票の、すべての版とデータの組（--only の帳票だけ）。 */
async function listCases(only) {
  const catalog = JSON.parse(await readFile(join(FORMS_DIRECTORY, 'catalog.json'), 'utf8'));
  return listCompareCases(catalog, FORMS_DIRECTORY, only);
}

async function renderInChrome(page, baseUrl, testCase, file) {
  await page.goto(`${baseUrl}?${testCase.query}`);
  await page.waitForSelector('.pl-document[data-pl-ready="true"]', { timeout: 20_000 });
  const pdf = await page.pdf({ preferCSSPageSize: true, printBackground: false });
  await writeFile(file, pdf);
  return pdfPageCount(file);
}

async function renderInJava(classpath, fonts, testCase, file) {
  const result = spawnSync(
    'java',
    [
      '-Dfile.encoding=UTF-8',
      '-cp',
      classpath,
      'dev.paperloom.pdf.RenderCommand',
      testCase.definition,
      testCase.data,
      file,
      '--fonts',
      fonts,
      '--assets',
      FORMS_DIRECTORY,
    ],
    { encoding: 'utf8' },
  );
  if (result.status !== 0) throw new Error(`Java で描けません：${result.stderr.trim()}`);
  return pdfPageCount(file);
}

function report(result, threshold) {
  const worst = Math.max(0, ...result.differences);
  const label = result.error ? 'NG  ' : result.ok ? 'OK  ' : 'NG  ';
  const detail = result.error
    ? result.error
    : `ページ ブラウザ ${result.chromePages}・Java ${result.javaPages}、違う画素 最大 ${worst.toFixed(2)}%（上限 ${threshold}%）`;
  console.log(`${label} ${result.name}：${detail}`);
}

/** 1つの組を両方で描いて比べる。 */
async function checkCase(page, url, classpath, options, testCase) {
  const chromeFile = join(options.out, `${testCase.name}-browser.pdf`);
  const javaFile = join(options.out, `${testCase.name}-java.pdf`);
  const result = { name: testCase.name, differences: [] };
  try {
    result.chromePages = await renderInChrome(page, url, testCase, chromeFile);
    result.javaPages = await renderInJava(classpath, options.fonts, testCase, javaFile);
    result.differences = await comparePdfPages(chromeFile, javaFile);
    result.ok =
      result.chromePages === result.javaPages &&
      result.differences.every((percent) => percent <= options.threshold);
  } catch (error) {
    result.ok = false;
    result.error = error instanceof Error ? error.message : String(error);
  }
  report(result, options.threshold);
  return result;
}

async function checkPrerequisites(options) {
  await access(join(APP_DIRECTORY, 'index.html')).catch(() => {
    throw new Error('画面がビルドされていません。先に npm run build を実行してください');
  });
  await access(options.fonts).catch(() => {
    throw new Error(
      `書体のフォルダがありません：${options.fonts}（packages/pdfbox/scripts/download-fonts.sh で取得）`,
    );
  });
  if (!hasPdftoppm()) throw new Error('pdftoppm（poppler）が見つかりません');
}

async function main() {
  const options = parseArguments(process.argv.slice(2));
  // --only の誤りは、時間のかかるライブラリの作成より前に知らせる。
  const cases = await listCases(options.only);
  await checkPrerequisites(options);
  const classpath = await buildLibrary();
  await mkdir(options.out, { recursive: true });
  // Chrome を起動できなかったときも、サーバーを閉じてプロセスを終わらせる（withAppInChrome）。
  const results = await withAppInChrome(APP_DIRECTORY, {}, async (page, url) => {
    const checked = [];
    for (const testCase of cases) {
      checked.push(await checkCase(page, url, classpath, options, testCase));
    }
    return checked;
  });
  await writeFile(join(options.out, 'result.json'), `${JSON.stringify(results, null, 2)}\n`);
  const failures = results.filter((result) => !result.ok).length;
  console.log(
    `\n${results.length} 件中 ${results.length - failures} 件が一致、${failures} 件が不一致`,
  );
  process.exitCode = failures === 0 ? 0 : 1;
}

main().catch((error) => {
  console.error(error instanceof Error ? error.message : error);
  if (error instanceof UsageError) console.error(USAGE);
  process.exitCode = error instanceof UsageError ? 2 : 1;
});
