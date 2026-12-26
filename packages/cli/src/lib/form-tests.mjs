// 期待値ファイルを読み、帳票の一覧（catalog.json）の帳票定義と印字データに結び付ける。
import { readdir, readFile } from 'node:fs/promises';
import { basename, dirname, join, resolve } from 'node:path';
import { resolveDefinition } from '@paperloom/core';
import { parseFormTest } from '@paperloom/testing';
import { issueText } from './issue-text.mjs';

/** @typedef {import('@paperloom/testing').FormTest} FormTest */
/** @typedef {import('@paperloom/core').FormDefinition} FormDefinition */

/**
 * @typedef {object} FormTestCase 1つの期待値ファイルと、それを描くためのファイル
 * @property {string} name 期待値ファイルの名前（拡張子を除く）
 * @property {FormTest} test 期待値
 * @property {string} definitionFile 帳票定義のファイル
 * @property {string} dataFile 印字データのファイル
 */

/**
 * フォルダの中の期待値ファイルをすべて読む。
 *
 * @param {string} directory 期待値ファイルのフォルダ
 * @param {string} catalogFile 帳票の一覧（catalog.json）
 * @param {readonly string[]} only 動かす期待値ファイルの名前（拡張子を除く）か帳票の id。空ならすべて
 * @returns {Promise<FormTestCase[]>} 名前の順
 * @throws {Error} 形の誤り、一覧にない帳票・版・データ、only に合うものがないとき
 * @example await loadFormTests('samples/tests', 'samples/catalog.json', ['itemLabel'])
 */
export async function loadFormTests(directory, catalogFile, only) {
  const catalog = await readJson(catalogFile);
  const formsDirectory = dirname(catalogFile);
  const files = (await readdir(directory)).filter((file) => file.endsWith('.json')).sort();
  const cases = await Promise.all(
    files.map(async (file) =>
      caseOf(file, await readJson(join(directory, file)), catalog, formsDirectory),
    ),
  );
  // 書き間違えた指定で1件も確かめずに成功と出さないよう、合わない指定は失敗にする。
  const names = cases.flatMap(({ name, test }) => [name, test.form]);
  const unknown = only.filter((name) => !names.includes(name));
  if (unknown.length > 0) {
    throw new Error(
      `--only に、期待値ファイルのないものがあります：${unknown.join('、')}（指定できるもの：${[...new Set(names)].join('、')}）`,
    );
  }
  if (cases.length === 0) throw new Error(`期待値ファイルがありません：${directory}`);
  return cases.filter(
    ({ name, test }) => only.length === 0 || only.includes(name) || only.includes(test.form),
  );
}

/**
 * @param {string} file 期待値ファイルの名前
 * @param {unknown} input 期待値ファイルの中身
 * @param {{ forms: { id: string, versions: { version: number, file: string }[], datasets?: { id: string, file: string }[] }[] }} catalog 帳票の一覧
 * @param {string} formsDirectory catalog.json のあるフォルダ
 * @returns {FormTestCase}
 */
function caseOf(file, input, catalog, formsDirectory) {
  const parsed = parseFormTest(input);
  if (!parsed.ok) {
    const problems = parsed.problems.map(({ path, message }) => `  ${path || '/'} ${message}`);
    throw new Error(`期待値ファイル ${file} の形が正しくありません\n${problems.join('\n')}`);
  }
  const test = parsed.value;
  const form = catalog.forms.find(({ id }) => id === test.form);
  const version = form?.versions.find((item) => item.version === test.version);
  const dataset = form?.datasets?.find(({ id }) => id === test.dataset);
  if (version === undefined || dataset === undefined) {
    throw new Error(
      `期待値ファイル ${file} の帳票が、帳票の一覧にありません（${test.form} v${test.version}・データ ${test.dataset}）`,
    );
  }
  return {
    name: basename(file, '.json'),
    test,
    definitionFile: join(formsDirectory, version.file),
    dataFile: join(formsDirectory, dataset.file),
  };
}

/**
 * 帳票定義を読み、派生定義なら基の定義と重ねて検証する。
 *
 * @param {string} file 帳票定義のファイル
 * @returns {Promise<FormDefinition>} 検証した帳票定義
 * @throws {Error} 帳票定義に誤りがあるとき
 * @example const definition = await loadDefinition('samples/definitions/item-label-v2.json')
 */
export async function loadDefinition(file) {
  const result = await resolveDefinition(await readJson(file), (reference) =>
    readJson(resolve(dirname(file), reference)),
  );
  if (result.ok) return result.value;
  const problems = result.issues.map((issue) => `  ${issueText(issue)}`);
  throw new Error(`帳票定義 ${file} に誤りがあります\n${problems.join('\n')}`);
}

/**
 * @param {string} file
 * @returns {Promise<any>} JSON の中身（Windows のエディタが付ける BOM は除く）
 */
async function readJson(file) {
  return JSON.parse((await readFile(file, 'utf8')).replace(/^\uFEFF/, ''));
}
