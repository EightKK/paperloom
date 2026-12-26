// 描いて確かめる組（帳票の版と試し刷りのデータ）を、帳票の一覧（catalog.json）から作る。
import { join } from 'node:path';

/**
 * @typedef {object} CompareCase 帳票の版と試し刷りのデータの組
 * @property {string} name 組の名前（<帳票の id>-v<版>-<データの id>）
 * @property {string} form 帳票の id
 * @property {number} version 帳票定義の版
 * @property {string} dataset 試し刷りのデータの id
 * @property {string} query 描く画面の URL の問い合わせ（作例アプリでは form・version・dataset）
 * @property {string} definition 帳票定義のファイル
 * @property {string} data 印字データのファイル
 */

/**
 * 試し刷りのデータ（datasets）がある帳票の、すべての版とデータの組。
 * 公開版（publishedVersion）だけでなく、すべての版を比べる。SKILL の手順で版を上げる（-v2 を作る）ときは
 * 公開版を変えないので、公開版だけでは新しい版が Java と突き合わされないため。
 * カタログの検証（validate --catalog）も、すべての版とすべてのデータの組を確かめている。
 *
 * @param {{ forms: readonly { id: string, versions: readonly { version: number, file: string }[], datasets?: readonly { id: string, file: string }[] }[] }} catalog 読み込んだ catalog.json
 * @param {string} formsDirectory catalog.json のあるフォルダ（版とデータのファイルの起点）
 * @param {readonly string[]} only 比べる帳票の id（--only）。空ならすべて
 * @returns {CompareCase[]} 比べる組
 * @throws {Error} only に比べられない帳票（ない id・データのない帳票）があるとき、または比べる組が1つもないとき
 * @example listCompareCases(catalog, 'samples', ['itemLabel'])
 */
export function listCompareCases(catalog, formsDirectory, only) {
  const comparable = catalog.forms.filter((form) => (form.datasets ?? []).length > 0);
  const ids = comparable.map((form) => form.id);
  // 書き間違いやファイル名の指定で1件も比べずに「一致」と出さないよう、合わない指定は失敗にする。
  const unknown = only.filter((id) => !ids.includes(id));
  if (unknown.length > 0) {
    throw new Error(
      `--only に、比べられる帳票の id でないものがあります：${unknown.join('、')}` +
        `（帳票の一覧にない、または試し刷りのデータ（datasets）がない。指定できる id：${ids.join('、')}）`,
    );
  }
  const cases = comparable
    .filter((form) => only.length === 0 || only.includes(form.id))
    .flatMap((form) =>
      form.versions.flatMap((version) =>
        (form.datasets ?? []).map((dataset) => ({
          name: `${form.id}-v${version.version}-${dataset.id}`,
          form: form.id,
          version: version.version,
          dataset: dataset.id,
          query: `form=${form.id}&version=${version.version}&dataset=${dataset.id}`,
          definition: join(formsDirectory, version.file),
          data: join(formsDirectory, dataset.file),
        })),
      ),
    );
  if (cases.length === 0) {
    throw new Error(
      '比べる組がありません（帳票の一覧に、試し刷りのデータ（datasets）のある帳票がない）',
    );
  }
  return cases;
}

/**
 * 組を、組の名前か帳票の id で選ぶ。
 *
 * @param {readonly CompareCase[]} cases すべての組
 * @param {readonly string[]} only 組の名前か帳票の id（空ならすべて）
 * @returns {CompareCase[]} 選んだ組
 * @throws {Error} 合う組のない指定があるとき。書き間違えた指定で、確かめたつもりの組を飛ばさないため
 * @example selectCases(cases, ['itemLabel'])
 */
export function selectCases(cases, only) {
  const unknown = only.filter((id) => !cases.some(({ name, form }) => name === id || form === id));
  if (unknown.length > 0) throw new Error(`--only に合う組がありません：${unknown.join('、')}`);
  return cases.filter(
    ({ name, form }) => only.length === 0 || only.includes(name) || only.includes(form),
  );
}
