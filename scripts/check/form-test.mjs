// 帳票に正しい値が出ることを、業務の担当者が確かめた期待値（samples/tests）で確かめる（ADR 0010）。
// compare-renderers は2つの描き方が同じことを確かめるので、両方が同じ誤りをすると気づけない。ここでは、
// ブラウザと Java のそれぞれを期待値と比べる。
//
// 使い方：npm run build && npm run form-test -- [オプション]
//   --only <名前>          その期待値ファイル（拡張子を除いた名前）か、帳票の id だけを確かめる（何度でも）
//   --definition <ファイル> 一覧の帳票定義の代わりに使う帳票定義。直した定義や次の版を、同じ期待値で確かめるときに使う。
//                         期待値ファイルが1つに決まるように --only を付ける
//   --data <ファイル>      一覧の印字データの代わりに使う印字データ（--only で1つに決める）
//   --fonts <フォルダ>     Java が使う書体（TTF）。既定は環境変数 PAPERLOOM_FONTS、なければ fonts
//   --out <フォルダ>       出力先（既定：output/form-test）。両方の PDF と描画の記録、結果（result.json）を出す
// 相対パスは、コマンドを打った場所から読む（npm run が作業フォルダを変えても同じ）。
// 前もって必要なもの：Java 21 と Maven、Chrome
// 終了コード：期待値と違うところ・描けなかったものがあれば 1。引数の誤りは 2
import { mkdir, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { formatFormTestFailure } from '@paperloom/testing';
import {
  parseCommandArguments,
  resolveArgumentPath,
  runCommand,
  UsageError,
} from '../../packages/cli/src/lib/arguments.mjs';
import { checkFormTestCase } from '../lib/form-test-runner.mjs';
import { loadDefinition, loadFormTests } from '../../packages/cli/src/lib/form-tests.mjs';
import { buildJavaLibrary, fontDirectoryOf } from '../lib/java-library.mjs';
import { requireFonts } from '../../packages/cli/src/lib/java-renderer.mjs';
import { APP_NOT_BUILT_MESSAGE, FORMS_DIRECTORY, isAppBuilt } from '../lib/sample-app.mjs';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));
const USAGE =
  '使い方：npm run form-test -- [--only <名前>]... [--definition <ファイル>] [--data <ファイル>] [--fonts <フォルダ>] [--out <フォルダ>]';

/** @typedef {import('../../packages/cli/src/lib/form-tests.mjs').FormTestCase} FormTestCase */
/** @typedef {import('../lib/form-test-runner.mjs').CaseResult} CaseResult */

/**
 * @typedef {object} Options 読んだ引数。パスはすべて絶対パス
 * @property {string[]} only 確かめる期待値ファイルの名前か帳票の id（空ならすべて）
 * @property {string | undefined} definition 代わりに使う帳票定義
 * @property {string | undefined} data 代わりに使う印字データ
 * @property {string} fonts Java が使う書体（TTF）のフォルダ
 * @property {string} out 出力先
 */

/**
 * @param {readonly string[]} argv process.argv.slice(2)
 * @returns {Options} 読んだ引数
 * @throws {UsageError} 知らないオプション・値のないオプション・余分な引数のとき
 */
function parseArguments(argv) {
  const { values } = parseCommandArguments(
    argv,
    {
      only: { type: 'string', multiple: true },
      definition: { type: 'string' },
      data: { type: 'string' },
      fonts: { type: 'string' },
      out: { type: 'string' },
    },
    0,
  );
  /** @param {string | undefined} path */
  const pathOf = (path) => (path === undefined ? undefined : resolveArgumentPath(path));
  return {
    only: values.only ?? [],
    definition: pathOf(values.definition),
    data: pathOf(values.data),
    fonts: fontDirectoryOf(values.fonts),
    out: pathOf(values.out) ?? join(ROOT, 'output/form-test'),
  };
}

/**
 * 確かめる期待値と、描くファイル。--definition・--data があれば差し替える。
 *
 * @param {Options} options 読んだ引数
 * @returns {Promise<FormTestCase[]>}
 */
async function listCases(options) {
  const cases = await loadFormTests(
    join(FORMS_DIRECTORY, 'tests'),
    join(FORMS_DIRECTORY, 'catalog.json'),
    options.only,
  );
  if (options.definition === undefined && options.data === undefined) return cases;
  if (cases.length !== 1) {
    throw new UsageError(
      `--definition と --data は、--only で期待値ファイルを1つに決めて使ってください（今は ${cases.length} 個）`,
    );
  }
  const { definition, data } = options;
  // 次の版を同じ期待値で確かめられるよう、期待値の版は、代わりに使う帳票定義の版に読み替える。
  const version = definition === undefined ? undefined : (await loadDefinition(definition)).version;
  return cases.map((testCase) => ({
    ...testCase,
    test: { ...testCase.test, version: version ?? testCase.test.version },
    definitionFile: definition ?? testCase.definitionFile,
    dataFile: data ?? testCase.dataFile,
  }));
}

/** @param {CaseResult} result 1つの期待値ファイルの結果 */
function report({ name, failures, unmeasured, error }) {
  const isOk = error === undefined && failures.length === 0;
  const note =
    unmeasured === 0 ? '' : `（ブラウザでは測れず、Java だけで確かめたもの ${unmeasured} 件）`;
  const detail = error ?? (isOk ? '期待値どおり' : `期待値と違うところ ${failures.length} 件`);
  console.log(`${isOk ? 'OK' : 'NG'}   ${name}：${detail}${note}`);
  for (const failure of failures) console.log(`       ${formatFormTestFailure(failure)}`);
}

/**
 * @param {Options} options 読んだ引数
 * @returns {Promise<number>} 終了コード
 */
async function checkAll(options) {
  // 期待値ファイルの誤りは、時間のかかるライブラリの作成より前に知らせる。
  const cases = await listCases(options);
  if (!(await isAppBuilt())) throw new Error(APP_NOT_BUILT_MESSAGE);
  await requireFonts(options.fonts);
  const classpath = await buildJavaLibrary();
  await mkdir(options.out, { recursive: true });
  /** @type {CaseResult[]} */
  const results = [];
  for (const testCase of cases) {
    const result = await checkFormTestCase(testCase, {
      file: join(options.out, testCase.name),
      fonts: options.fonts,
      classpath,
    });
    report(result);
    results.push(result);
  }
  await writeFile(join(options.out, 'result.json'), `${JSON.stringify(results, null, 2)}\n`);
  const failed = results.filter(({ error, failures }) => error || failures.length > 0).length;
  console.log(`\n${results.length} 件中 ${results.length - failed} 件が期待値どおり`);
  return failed === 0 ? 0 : 1;
}

await runCommand(USAGE, async () => {
  const options = parseArguments(process.argv.slice(2));
  return checkAll(options).catch((/** @type {unknown} */ error) => {
    if (error instanceof UsageError) throw error;
    console.error(error instanceof Error ? error.message : error);
    return 1;
  });
});
