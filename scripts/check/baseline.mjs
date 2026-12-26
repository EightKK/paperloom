// 承認済みの描画結果（基準。samples/baselines）を作り、比べ、承認する（ADR 0011）。3つは別の操作にし、
// 比べただけで基準が変わることがないようにする。
//
// 使い方：npm run build && npm run baseline -- <操作> [オプション]
//   create                 今の帳票を描き、承認の候補を output/baselines に書き出す
//   compare                今の帳票を描き、承認済みの基準と比べる。基準がない組は「未承認」として失敗にする
//   check-change <ファイル> 変更許可ファイル（samples/changes）の新しい版を描き、元の版の基準と比べる。
//                          許していない違いがあれば失敗にする
//   approve                候補を samples/baselines に写す。画像を人が見て、正しいと確かめた後にだけ使う
// オプション
//   --only <名前>           その組（itemLabel-v2-batch）か、帳票の id だけ（何度でも）
//   --all                   approve で、すべての候補を承認する（--only と一緒には使えない）
//   --baselines <フォルダ>  承認済みの基準の置き場（既定：samples/baselines）
//   --base-ref <参照>       git のその参照（origin/main など）にある基準と比べる
//   --definition <ファイル> 一覧の帳票定義の代わりに使う帳票定義（compare は --only で1組に決める。check-change でも使える）
//   --fonts <フォルダ>      書体（TTF）。既定は環境変数 PAPERLOOM_FONTS、なければ fonts
//   --out <フォルダ>        候補と結果（result.json）の出力先（既定：output/baselines）
// 前もって必要なもの：Java 21 と Maven、Chrome、poppler の pdftoppm と pdfinfo
// 終了コード：違い・未承認・描けないものがあれば 1。引数の誤りは 2
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { changePlanSchema } from '@paperloom/testing';
import {
  parseCommandArguments,
  resolveArgumentPath,
  runCommand,
  UsageError,
} from '../lib/arguments.mjs';
import { compareWithBaseline, describeComparison } from '../lib/baseline-compare.mjs';
import { conditionsOf, renderBaseline, replaceFiles } from '../lib/baseline-renderer.mjs';
import {
  approveCandidate,
  BASELINE_PATH,
  conditionProblems,
  extractBaselines,
  readBaseline,
} from '../lib/baselines.mjs';
import { unlistedBaselines } from '../lib/baseline-updates.mjs';
import { withAppInChrome } from '../lib/chrome.mjs';
import { listCompareCases } from '../lib/compare-cases.mjs';
import { loadDefinition } from '../lib/form-tests.mjs';
import { buildJavaLibrary, fontDirectoryOf, requireFonts } from '../lib/java-renderer.mjs';
import { readEnvironment } from '../lib/measurement.mjs';
import { hasPdftoppm } from '../lib/page-diff.mjs';
import {
  APP_DIRECTORY,
  APP_NOT_BUILT_MESSAGE,
  FORMS_DIRECTORY,
  FORMS_MOUNTS,
  isAppBuilt,
} from '../lib/sample-app.mjs';

const ROOT = fileURLToPath(new URL('../../', import.meta.url));
const OPERATIONS = ['create', 'compare', 'check-change', 'approve'];
const USAGE =
  '使い方：npm run baseline -- <create|compare|check-change <変更許可.json>|approve> [--only <名前>]... [--all] [--baselines <フォルダ>] [--base-ref <参照>] [--definition <ファイル>] [--fonts <フォルダ>] [--out <フォルダ>]';

/** @typedef {import('../lib/compare-cases.mjs').CompareCase} CompareCase */
/** @typedef {import('../lib/baseline-renderer.mjs').RendererContext} RendererContext */
/** @typedef {import('../lib/baseline-compare.mjs').BaselineComparison} BaselineComparison */
/** @typedef {import('@paperloom/testing').ChangePlan} ChangePlan */

/**
 * @typedef {object} Options 読んだ引数。パスはすべて絶対パス
 * @property {string} operation 操作
 * @property {string | undefined} planFile 変更許可ファイル
 * @property {string[]} only 組の名前か帳票の id
 * @property {boolean} all すべての候補を承認するか
 * @property {string} baselines 承認済みの基準の置き場
 * @property {string | undefined} baseRef 基準を読む git の参照
 * @property {string | undefined} definition 代わりに使う帳票定義
 * @property {string} fonts 書体のフォルダ
 * @property {string} out 出力先
 */

/**
 * @typedef {Partial<BaselineComparison> & { name: string, status: 'ok' | 'changed' | 'unapproved' | 'error', error?: string }} CaseResult
 *   1つの組の結果（result.json にこのまま書く）
 */

/**
 * @param {readonly string[]} argv process.argv.slice(2)
 * @returns {Options} 読んだ引数
 * @throws {UsageError} ない操作・操作に合わないオプションのとき
 */
function parseArguments(argv) {
  const { values, positionals } = parseCommandArguments(
    argv,
    {
      only: { type: 'string', multiple: true },
      all: { type: 'boolean' },
      baselines: { type: 'string' },
      'base-ref': { type: 'string' },
      definition: { type: 'string' },
      fonts: { type: 'string' },
      out: { type: 'string' },
    },
    2,
  );
  const [operation, planFile] = positionals;
  if (operation === undefined || !OPERATIONS.includes(operation)) {
    throw new UsageError(`操作（${OPERATIONS.join('・')}）を指定してください`);
  }
  if ((operation === 'check-change') !== (planFile !== undefined)) {
    throw new UsageError('変更許可ファイルは、check-change にだけ指定してください');
  }
  const only = values.only ?? [];
  const all = values.all === true;
  if (operation === 'approve' ? all === only.length > 0 : all) {
    throw new UsageError('approve には、--only か --all のどちらか1つを指定してください');
  }
  if (values.baselines !== undefined && values['base-ref'] !== undefined) {
    throw new UsageError('--baselines と --base-ref は、どちらか1つを指定してください');
  }
  /** @param {string | undefined} path */
  const pathOf = (path) => (path === undefined ? undefined : resolveArgumentPath(path));
  return {
    ...{ operation, planFile: pathOf(planFile), only, all, baseRef: values['base-ref'] },
    baselines: pathOf(values.baselines) ?? join(ROOT, BASELINE_PATH),
    definition: pathOf(values.definition),
    fonts: fontDirectoryOf(values.fonts),
    out: pathOf(values.out) ?? join(ROOT, 'output/baselines'),
  };
}

/**
 * @param {readonly string[]} only 組の名前か帳票の id（空ならすべて）
 * @returns {Promise<CompareCase[]>} 組
 * @throws {Error} 合う組のない指定があるとき
 */
async function listCases(only) {
  const catalog = JSON.parse(await readFile(join(FORMS_DIRECTORY, 'catalog.json'), 'utf8'));
  const cases = listCompareCases(catalog, FORMS_DIRECTORY, []);
  const unknown = only.filter((id) => !cases.some(({ name, form }) => name === id || form === id));
  if (unknown.length > 0) throw new Error(`--only に合う組がありません：${unknown.join('、')}`);
  return cases.filter(
    ({ name, form }) => only.length === 0 || only.includes(name) || only.includes(form),
  );
}

/**
 * Chrome と Java を用意し、描く処理を動かす。
 *
 * @template T
 * @param {Options} options 読んだ引数
 * @param {Record<string, string>} mounts サンプルアプリの配信に割り当てるフォルダ
 * @param {(context: RendererContext) => Promise<T>} main 描く処理
 * @returns {Promise<T>}
 */
async function withRenderers({ fonts }, mounts, main) {
  if (!(await isAppBuilt())) throw new Error(APP_NOT_BUILT_MESSAGE);
  await requireFonts(fonts);
  if (!hasPdftoppm()) throw new Error('pdftoppm（poppler）が見つかりません');
  const classpath = await buildJavaLibrary();
  return withAppInChrome(APP_DIRECTORY, mounts, async (page, url) => {
    const chrome = page.context().browser()?.version() ?? '不明';
    const environment = await readEnvironment(chrome, fonts);
    return main({ page, url, classpath, fonts, environment });
  });
}

/**
 * 1つの組を描き、基準があれば比べる。
 *
 * @param {RendererContext} context 描くのに要るもの
 * @param {{ testCase: CompareCase, approvedDirectory?: string, plan?: ChangePlan, out: string }} target 描く組と、比べる基準
 * @returns {Promise<CaseResult>}
 */
async function checkCase(context, { testCase, approvedDirectory, plan, out }) {
  const { name } = testCase;
  try {
    const directory = join(out, name);
    await renderBaseline(context, testCase, directory);
    if (approvedDirectory === undefined) return { name, status: 'ok' };
    const approved = await readBaseline(approvedDirectory);
    if (approved === undefined) return { name, status: 'unapproved' };
    const current = await readBaseline(directory);
    if (current === undefined) throw new Error(`描画結果を読めません：${directory}`);
    const comparison = await compareWithBaseline(approved, current, plan);
    return { name, status: comparison.ok ? 'ok' : 'changed', ...comparison };
  } catch (error) {
    return { name, status: 'error', error: error instanceof Error ? error.message : String(error) };
  }
}

const UNLISTED_MESSAGE =
  '帳票の一覧にない基準です（帳票を一覧から外したときは、この基準のフォルダも削除してください）';

const STATUS_TEXT = {
  ok: 'OK  ',
  changed: 'NG  ',
  unapproved: '未承認',
  error: 'NG  ',
};

/** @param {CaseResult} result 1つの組の結果 */
function report(result) {
  const { name, status, error } = result;
  const detail = {
    ok: '',
    changed: '：承認した結果と違います',
    unapproved: '：承認済みの基準がありません（候補を確かめて、approve で承認してください）',
    error: `：${error}`,
  }[status];
  console.log(`${STATUS_TEXT[status]} ${name}${detail}`);
  if (result.findings === undefined) return;
  const { problems = [], findings, images = [], notes = [], ok = false } = result;
  for (const line of describeComparison({ problems, findings, images, notes, ok })) {
    console.log(`       ${line}`);
  }
}

/**
 * @param {Options} options 読んだ引数
 * @param {readonly CaseResult[]} results 組ごとの結果
 * @returns {Promise<number>} 終了コード
 */
async function finish({ out }, results) {
  await writeFile(join(out, 'result.json'), `${JSON.stringify(results, null, 2)}\n`);
  const count = (/** @type {CaseResult['status']} */ status) =>
    results.filter((result) => result.status === status).length;
  console.log(
    `\n${results.length} 件：合格 ${count('ok')}・違い ${count('changed')}・未承認 ${count('unapproved')}・失敗 ${count('error')}（出力先：${out}）`,
  );
  return count('ok') === results.length ? 0 : 1;
}

/**
 * @param {Options} options 読んだ引数
 * @returns {Promise<string>} 比べる基準の置き場
 */
function baselineDirectoryOf({ baselines, baseRef, out }) {
  return baseRef === undefined
    ? Promise.resolve(baselines)
    : extractBaselines(ROOT, baseRef, join(out, '.base'));
}

/**
 * create と compare。
 *
 * @param {Options} options 読んだ引数
 * @returns {Promise<number>} 終了コード
 */
async function renderAll(options) {
  const { operation, out, definition } = options;
  let cases = await listCases(options.only);
  /** @type {Record<string, string>} */
  let mounts = FORMS_MOUNTS;
  if (definition !== undefined) {
    const [testCase] = cases;
    if (testCase === undefined || cases.length > 1) {
      throw new UsageError('--definition は、--only で1つの組に決めて使ってください');
    }
    const replaced = replaceFiles(testCase, { definition });
    cases = [replaced.testCase];
    mounts = replaced.mounts;
  }
  await mkdir(out, { recursive: true });
  const approvedRoot = operation === 'compare' ? await baselineDirectoryOf(options) : undefined;
  const unlisted =
    approvedRoot === undefined || options.only.length > 0
      ? []
      : await unlistedBaselines(
          approvedRoot,
          cases.map(({ name }) => name),
        );
  const results = await withRenderers(options, mounts, async (context) => {
    /** @type {CaseResult[]} */
    const checked = unlisted.map((name) => ({ name, status: 'error', error: UNLISTED_MESSAGE }));
    checked.forEach(report);
    for (const testCase of cases) {
      const approvedDirectory =
        approvedRoot === undefined ? {} : { approvedDirectory: join(approvedRoot, testCase.name) };
      const result = await checkCase(context, { testCase, ...approvedDirectory, out });
      report(result);
      checked.push(result);
    }
    return checked;
  });
  return finish(options, results);
}

/**
 * check-change。
 *
 * @param {Options} options 読んだ引数
 * @param {string} planFile 変更許可ファイル
 * @returns {Promise<number>} 終了コード
 */
async function checkChange(options, planFile) {
  const plan = await readPlan(planFile);
  const { form, fromVersion, toVersion, dataset, datasetAfter = dataset } = plan;
  const { definition, out } = options;
  const cases = await listCases([form]);
  const source = cases.find((item) => item.version === fromVersion && item.dataset === dataset);
  if (source === undefined) {
    throw new Error(`変更前の組が、帳票の一覧にありません：${form} v${fromVersion}・${dataset}`);
  }
  if (definition !== undefined && (await loadDefinition(definition)).version !== toVersion) {
    throw new Error(
      `--definition の帳票定義の版が、変更許可の toVersion（${toVersion}）と違います`,
    );
  }
  // --definition の新しい版は、まだ一覧になくてよい。データは、同じ帳票のものを使う。
  const target = cases.find(
    (item) =>
      item.dataset === datasetAfter && (definition !== undefined || item.version === toVersion),
  );
  if (target === undefined) {
    throw new Error(`変更後の組が、帳票の一覧にありません：${form} v${toVersion}・${datasetAfter}`);
  }
  const { testCase, mounts } = replaceFiles(target, { definition });
  const name = `${form}-v${toVersion}-${datasetAfter}`;
  await mkdir(out, { recursive: true });
  const approvedDirectory = join(await baselineDirectoryOf(options), source.name);
  const result = await withRenderers(options, mounts, (context) =>
    checkCase(context, {
      testCase: { ...testCase, name, version: toVersion },
      ...{ approvedDirectory, plan, out },
    }),
  );
  report(result);
  return finish(options, [result]);
}

/**
 * @param {string} file 変更許可ファイル
 * @returns {Promise<ChangePlan>}
 * @throws {Error} 形の誤りがあるとき
 */
async function readPlan(file) {
  const parsed = changePlanSchema.safeParse(JSON.parse(await readFile(file, 'utf8')));
  if (parsed.success) return parsed.data;
  const problems = parsed.error.issues.map(
    ({ path, message }) => `  /${path.join('/')} ${message}`,
  );
  throw new Error(`変更許可ファイル ${file} の形が正しくありません\n${problems.join('\n')}`);
}

/**
 * approve。描いた後に帳票定義やデータが変わった候補は、見て確かめたものと違うので承認しない。
 *
 * @param {Options} options 読んだ引数
 * @returns {Promise<number>} 終了コード
 */
async function approve(options) {
  const { fonts } = await readEnvironment('', options.fonts);
  let failed = 0;
  for (const testCase of await listCases(options.only)) {
    const directory = join(options.out, testCase.name);
    const reasons = await staleReasons(testCase, await readBaseline(directory), fonts);
    if (reasons.length === 0) {
      await approveCandidate(directory, join(options.baselines, testCase.name));
      console.log(`承認 ${testCase.name}`);
      continue;
    }
    failed += 1;
    console.log(`NG   ${testCase.name}：${reasons.join('、')}`);
  }
  return failed === 0 ? 0 : 1;
}

/**
 * @param {CompareCase} testCase 組
 * @param {import('../lib/baselines.mjs').Baseline | undefined} candidate 候補
 * @param {Readonly<Record<string, string>>} fonts 書体のハッシュ
 * @returns {Promise<string[]>} 承認できない理由。なければ空
 */
async function staleReasons(testCase, candidate, fonts) {
  if (candidate === undefined)
    return ['候補がありません（先に create か compare を実行してください）'];
  const definition = await loadDefinition(testCase.definition);
  const isSameDefinition = JSON.stringify(definition) === JSON.stringify(candidate.definition);
  const problems = conditionProblems(
    candidate.info.conditions,
    await conditionsOf(testCase, fonts),
  );
  return [
    ...(isSameDefinition ? [] : ['候補を描いた後に、帳票定義が変わっています']),
    ...problems.map((problem) => problem.replace('承認した', '候補を描いた')),
  ];
}

await runCommand(USAGE, async () => {
  const options = parseArguments(process.argv.slice(2));
  const { operation, planFile } = options;
  const main =
    planFile !== undefined
      ? checkChange(options, planFile)
      : operation === 'approve'
        ? approve(options)
        : renderAll(options);
  return main.catch((/** @type {unknown} */ error) => {
    if (error instanceof UsageError) throw error;
    console.error(error instanceof Error ? error.message : error);
    return 1;
  });
});
