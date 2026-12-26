// 期待値の検査（form-test）が、誤った帳票を本当に見つけることを確かめる（ADR 0010）。
// 作例の帳票定義をわざと誤らせ、同じ定義をブラウザと Java の両方で描く。2つの描画の結果は一致するので
// compare-renderers では見つからない誤りを、期待値との違いとして両方で見つけられなければ失敗にする。
//
// 使い方：npm run build && npm run form-test-mutations -- [--fonts <フォルダ>]
// 出力先：output/form-test-mutations（誤らせた帳票定義・両方の PDF と描画の記録）
// 前もって必要なもの：Java 21 と Maven、Chrome
// 終了コード：見つけられなかった誤りがあれば 1。引数の誤りは 2
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { formatFormTestFailure } from '@paperloom/testing';
import { parseCommandArguments, runCommand } from '../../packages/cli/src/lib/arguments.mjs';
import { checkFormTestCase } from '../lib/form-test-runner.mjs';
import { loadFormTests } from '../../packages/cli/src/lib/form-tests.mjs';
import { buildJavaLibrary, fontDirectoryOf } from '../lib/java-library.mjs';
import { requireFonts } from '../../packages/cli/src/lib/java-renderer.mjs';
import { APP_NOT_BUILT_MESSAGE, FORMS_DIRECTORY, isAppBuilt } from '../lib/sample-app.mjs';

const OUTPUT = fileURLToPath(new URL('../../output/form-test-mutations/', import.meta.url));
const USAGE = '使い方：npm run form-test-mutations -- [--fonts <フォルダ>]';
const GRAND_TOTAL_PATH = '/body/children/13/children/1';

/** @typedef {import('../../packages/cli/src/lib/form-tests.mjs').FormTestCase} FormTestCase */
/** @typedef {import('../lib/form-test-runner.mjs').CaseResult} CaseResult */
/** @typedef {import('@paperloom/testing').FormTestFailure} FormTestFailure */

/**
 * @typedef {object} Mutation わざと入れる誤り
 * @property {string} name 誤りの名前（出力するファイルの名前にも使う）
 * @property {string} description 何を誤らせるか
 * @property {string} test 使う期待値ファイルの名前
 * @property {boolean} [onlyIds] id で指した期待値だけを使うか
 * @property {(definition: any) => void} edit 帳票定義を書き換える
 * @property {(failure: FormTestFailure) => boolean} [finds] 両方の描画で見つかるはずの違い
 * @property {string} [error] 描く前に見つかるはずの検証結果のコード。finds も error もなければ、期待値どおりのはず
 */

/** @type {readonly Mutation[]} */
const MUTATIONS = [
  {
    name: 'grand-total-on-every-page',
    description: '総合計を最後のページだけに出す条件を消す',
    test: 'sales-ledger-v1',
    edit: (definition) => delete definition.body.children[13].when,
    finds: ({ code, path, position }) =>
      code === 'visible' && path === GRAND_TOTAL_PATH && position?.page === 1,
  },
  {
    name: 'subtotals-counted-twice',
    description: 'detailWhen を消して、小計の行も合計に入れる',
    test: 'sales-ledger-v1',
    edit: (definition) => delete definition.inputs.lists.lines.detailWhen,
    finds: ({ code, path, actual }) =>
      code === 'value' && path === GRAND_TOTAL_PATH && actual === 21010400,
  },
  {
    name: 'qr-of-lot-number',
    description: 'QRコードの参照元だけを、現品票番号からロットに変える',
    test: 'item-label-v2-batch',
    edit: (definition) => {
      componentOf(definition, 'tagQr').field = 'lotNumber';
    },
    finds: ({ code, id }) => code === 'source_field' && id === 'tagQr',
  },
  {
    name: 'sibling-inserted-first',
    description: '先頭に部品を足して場所（JSON Pointer）をずらしても、id で同じ部品を追える',
    test: 'item-label-v2-batch',
    onlyIds: true,
    edit: (definition) => definition.body.children.unshift(EXTRA_TEXT),
  },
  {
    name: 'duplicated-id',
    description: '同じ id の部品を足す',
    test: 'item-label-v2-batch',
    edit: (definition) => definition.body.children.push({ ...EXTRA_TEXT, id: 'tagQr' }),
    error: 'reference.duplicate_id',
  },
];

const EXTRA_TEXT = { type: 'text', text: '.', xMm: 1, yMm: 1, widthMm: 2, heightMm: 3 };

/**
 * @param {any} definition 帳票定義
 * @param {string} id body の直下の部品の id
 * @returns {Record<string, unknown>} 部品
 */
function componentOf(definition, id) {
  const component = definition.body.children.find(
    (/** @type {{ id?: string }} */ child) => child.id === id,
  );
  if (component === undefined) throw new Error(`帳票定義に、id「${id}」の部品がありません`);
  return component;
}

/**
 * 帳票定義を誤らせたファイルを作り、それを描く期待値を返す。
 *
 * @param {Mutation} mutation 入れる誤り
 * @param {FormTestCase} testCase 誤らせる前の期待値と帳票定義
 * @returns {Promise<FormTestCase>}
 */
async function mutatedCaseOf(mutation, testCase) {
  const original = await readFile(testCase.definitionFile, 'utf8');
  const definition = JSON.parse(original);
  mutation.edit(definition);
  // 作例の定義が変わって書き換えが空振りになったまま、確かめたことにしない。
  if (JSON.stringify(definition) === JSON.stringify(JSON.parse(original))) {
    throw new Error(
      `${mutation.name}：帳票定義が変わっていません。書き換えるところを直してください`,
    );
  }
  const definitionFile = join(OUTPUT, `${mutation.name}.json`);
  await writeFile(definitionFile, `${JSON.stringify(definition, null, 2)}\n`);
  const assertions = testCase.test.assertions.filter(
    ({ id }) => !mutation.onlyIds || id !== undefined,
  );
  return {
    ...testCase,
    name: mutation.name,
    test: { ...testCase.test, assertions },
    definitionFile,
  };
}

/**
 * @param {Mutation} mutation 入れた誤り
 * @param {CaseResult} result 確かめた結果
 * @returns {boolean} 誤りを、ねらったとおりに見つけたか
 */
function isDetected({ finds, error }, result) {
  if (error !== undefined) return result.error?.includes(error) ?? false;
  if (result.error !== undefined) return false;
  if (finds === undefined) return result.failures.length === 0;
  const renderers = result.failures.filter(finds).map(({ renderer }) => renderer);
  return renderers.includes('browser') && renderers.includes('java');
}

/**
 * @param {string} fonts Java が使う書体（TTF）のフォルダ
 * @returns {Promise<number>} 終了コード
 */
async function checkMutations(fonts) {
  if (!(await isAppBuilt())) throw new Error(APP_NOT_BUILT_MESSAGE);
  await requireFonts(fonts);
  const testCases = await loadFormTests(
    join(FORMS_DIRECTORY, 'tests'),
    join(FORMS_DIRECTORY, 'catalog.json'),
    [],
  );
  const classpath = await buildJavaLibrary();
  await mkdir(OUTPUT, { recursive: true });
  let missed = 0;
  for (const mutation of MUTATIONS) {
    const testCase = testCases.find(({ name }) => name === mutation.test);
    if (testCase === undefined) throw new Error(`期待値ファイルがありません：${mutation.test}`);
    const mutated = await mutatedCaseOf(mutation, testCase);
    const file = join(OUTPUT, mutation.name);
    const result = await checkFormTestCase(mutated, { file, fonts, classpath });
    const isOk = isDetected(mutation, result);
    console.log(`${isOk ? 'OK' : 'NG'}   ${mutation.name}：${mutation.description}`);
    if (isOk) continue;
    missed += 1;
    if (result.error !== undefined) console.log(`       ${result.error}`);
    for (const failure of result.failures) console.log(`       ${formatFormTestFailure(failure)}`);
  }
  console.log(`\n${MUTATIONS.length} 件中 ${MUTATIONS.length - missed} 件がねらいどおり`);
  return missed === 0 ? 0 : 1;
}

await runCommand(USAGE, async () => {
  const { values } = parseCommandArguments(process.argv.slice(2), { fonts: { type: 'string' } }, 0);
  return checkMutations(fontDirectoryOf(values.fonts)).catch((/** @type {unknown} */ error) => {
    console.error(error instanceof Error ? error.message : error);
    return 1;
  });
});
