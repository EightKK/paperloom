// バーコードの読取試験の対象を並べる。帳票の一覧（samples/catalog.json）・得意先別ラベル（samples/labels）・
// 試験用の定義（test/rendering/scan）のうち、バーコードのある帳票をすべて対象にする。
import { readdir, readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { listCompareCases } from '../../packages/cli/src/lib/form-cases.mjs';
import { loadDefinition } from '../../packages/cli/src/lib/form-tests.mjs';

/** @typedef {import('@paperloom/core').FormDefinition} FormDefinition */

/**
 * @typedef {object} ScanCase 帳票定義と印字データの組
 * @property {string} name 組の名前
 * @property {string} form 帳票の id
 * @property {string} definitionFile 帳票定義のファイル
 * @property {string} dataFile 印字データのファイル
 * @property {FormDefinition} definition 帳票定義（派生定義は、基の定義と重ねた後のもの）
 * @property {boolean} isLabel ラベルプリンタの言語のデータも試験するか
 */

/**
 * @param {string} root リポジトリの最上位
 * @returns {Promise<ScanCase[]>} バーコードのある組
 * @throws {Error} scan-tests.json に、バーコードのない帳票か、ない帳票が書いてあるとき
 * @example await listScanCases('/repo')
 */
export async function listScanCases(root) {
  const samples = join(root, 'samples');
  const settings = await readJson(join(samples, 'scan-tests.json'));
  /** @type {string[]} */
  const labelForms = settings.labelPrinterForms;
  const catalog = await readJson(join(samples, 'catalog.json'));
  const files = [
    ...listCompareCases(catalog, samples, []).map(({ name, definition, data }) => ({
      ...{ name, definitionFile: definition, dataFile: data, isLabel: false },
    })),
    ...(await customerLabels(samples)),
    {
      name: 'gs1Separators',
      definitionFile: join(root, 'test/rendering/scan/gs1-separators.json'),
      dataFile: join(root, 'test/rendering/scan/gs1-separators-data.json'),
      isLabel: true,
    },
  ];
  const loaded = await Promise.all(
    files.map(async (file) => {
      const definition = await loadDefinition(file.definitionFile);
      const isLabel = file.isLabel || labelForms.includes(definition.id);
      return { ...file, definition, form: definition.id, isLabel };
    }),
  );
  const cases = loaded.filter(({ definition }) => hasBarcode(definition));
  // 書き間違えた id を、試験したものと取り違えないようにする。
  const unknown = labelForms.filter((id) => !cases.some(({ form }) => form === id));
  if (unknown.length > 0) {
    throw new Error(
      `scan-tests.json に、バーコードのある帳票でない id があります：${unknown.join('、')}`,
    );
  }
  return cases;
}

/**
 * @param {string} samples samples のフォルダ
 */
async function customerLabels(samples) {
  const names = (await readdir(join(samples, 'labels'))).filter((name) => name.endsWith('.json'));
  return names.sort().map((name) => ({
    name: name.replace(/\.json$/, ''),
    definitionFile: join(samples, 'labels', name),
    // データは版によらず共通で、名前に版の番号が付かない。
    dataFile: join(samples, 'data/labels', name.replace(/-v\d+\.json$/, '.json')),
    isLabel: false,
  }));
}

/**
 * @param {unknown} value 帳票定義の中の値
 * @returns {boolean} バーコードの部品か列があるか
 */
function hasBarcode(value) {
  if (typeof value !== 'object' || value === null) return false;
  return 'symbology' in value || Object.values(value).some(hasBarcode);
}

/**
 * @param {string} file JSON のファイル
 */
async function readJson(file) {
  return JSON.parse(await readFile(file, 'utf8'));
}
