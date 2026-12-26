// 共通部品ごとの、使っている帳票の一覧。共通部品を直す前に、影響する帳票を確かめる。描画はしない。
import { join } from 'node:path';
import { listPartUsages } from '@paperloom/core';
import { loadDefinitionFile } from '@paperloom/core/cli';
import { readCatalog } from '../checks.mjs';
import { loadSettings, readJsonFile } from '../config.mjs';
import { EXIT_CODES, SettingsError } from '../errors.mjs';
import { parseCommandArguments } from '../lib/arguments.mjs';

/**
 * @typedef {object} UsedForm 共通部品を使う帳票の版
 * @property {string} id 帳票の id
 * @property {number} version 帳票定義の版
 * @property {string} title 帳票の名前
 * @property {string} file 帳票定義のファイル（帳票の一覧のあるフォルダから）
 * @property {boolean} isPublished 公開中の版か
 * @property {string} [base] 派生定義のとき、基の帳票定義（extends）
 */

/** @type {import('../main.mjs').Command} */
export const parts = {
  usage:
    'paperloom parts [--part <共通部品の id か、ファイル>]… [--config <設定ファイル>] [--json]',
  async run(argv, { print }) {
    const { values } = parseCommandArguments(
      argv,
      { config: { type: 'string' }, part: { type: 'string', multiple: true } },
      0,
    );
    const { forms, unreadable } = await readForms(await loadSettings(values));
    const usages = select(listPartUsages(forms), values.part ?? []);
    for (const line of [...usages.flatMap(linesOf), ...linesOfUnreadable(unreadable)]) print(line);
    // 分からない帳票定義が残っているときは、ないと言い切らない。
    if (usages.length === 0 && unreadable.length === 0) {
      print('共通部品を使っている帳票はありません');
    }
    const result = {
      parts: usages.map(({ forms: used, ...part }) => ({
        ...part,
        forms: used.map(({ form, places }) => ({ ...form, places })),
      })),
      unreadable,
    };
    return { exitCode: unreadable.length > 0 ? EXIT_CODES.failed : EXIT_CODES.ok, result };
  },
};

/** @typedef {{ id: string, version: number, file: string, reason: string }} UnreadableForm 誤りがあり、使っている共通部品が分からない版 */
/** @typedef {import('@paperloom/core').PartUsage<UsedForm>} Usage */

/**
 * 帳票の一覧のすべての版を読み、組み込んだ共通部品を集める。公開中でない版も、公開に切り替えると影響を受けるので含める。
 *
 * @param {import('../config.mjs').Settings} settings
 * @returns {Promise<{ forms: import('@paperloom/core').FormWithParts<UsedForm>[], unreadable: UnreadableForm[] }>}
 */
async function readForms(settings) {
  const { forms: catalogForms } = await readCatalog(settings);
  /** @type {import('@paperloom/core').FormWithParts<UsedForm>[]} */
  const forms = [];
  /** @type {UnreadableForm[]} */
  const unreadable = [];
  for (const { id, title, publishedVersion, versions } of catalogForms) {
    for (const { version, file } of versions) {
      const path = join(settings.formsDirectory, file);
      const definition = await loadDefinitionFile(path);
      if (!definition.ok) {
        const [first] = definition.issues.filter(({ severity }) => severity === 'error');
        unreadable.push({ id, version, file, reason: first?.message ?? '' });
      } else if (definition.parts.length > 0) {
        const base = await baseOf(path);
        const isPublished = version === publishedVersion;
        const form = { id, version, title, file, isPublished, ...(base ? { base } : {}) };
        forms.push({ form, file, parts: definition.parts });
      }
    }
  }
  return { forms, unreadable };
}

/**
 * @param {string} file 検証を通った帳票定義のファイル
 * @returns {Promise<string | undefined>} 派生定義なら、基の帳票定義（extends）
 */
async function baseOf(file) {
  const json = /** @type {{ extends?: string }} */ (await readJsonFile(file, '帳票定義'));
  return json.extends;
}

/**
 * 指定した共通部品だけを選ぶ。
 *
 * @param {readonly Usage[]} usages すべての共通部品
 * @param {readonly string[]} only 共通部品の id か、ファイル（帳票の一覧のあるフォルダから）。空ならすべて
 * @returns {Usage[]}
 * @throws {SettingsError} 合う共通部品のない指定があるとき。書き間違えた指定を「影響なし」と見誤らないようにする
 */
function select(usages, only) {
  const matches = (/** @type {Usage} */ { id, file }, /** @type {string} */ name) =>
    id === name || file === name;
  const unknown = only.filter((name) => !usages.some((usage) => matches(usage, name)));
  if (unknown.length > 0) {
    const names = [...new Set(usages.map(({ id }) => id))].join('、') || 'なし';
    throw new SettingsError(
      `--part に、どの帳票も使っていないものがあります：${unknown.join('、')}（使っている共通部品の id：${names}）`,
    );
  }
  return usages.filter((usage) => only.length === 0 || only.some((name) => matches(usage, name)));
}

/**
 * @param {Usage} usage 共通部品と使用先
 * @returns {string[]} 人が読む形の行
 */
function linesOf({ id, version, title, file, forms }) {
  return [
    `共通部品 ${id} 第${version}版「${title}」：${file}（${forms.length} 件の帳票定義で使用）`,
    ...forms.map(({ form, places }) => {
      const notes = [
        form.isPublished ? '公開中' : '公開中ではない',
        ...(form.base === undefined ? [] : [`${form.base} の派生定義`]),
      ].join('、');
      const where = places
        .map((place) =>
          place.parentId === undefined ? place.id : `${place.id}（${place.parentId} の中）`,
        )
        .join('、');
      return `  ${form.id} 第${form.version}版「${form.title}」（${notes}）　使う場所：${where}`;
    }),
  ];
}

/**
 * @param {readonly UnreadableForm[]} unreadable
 * @returns {string[]} 人が読む形の行
 */
function linesOfUnreadable(unreadable) {
  if (unreadable.length === 0) return [];
  return [
    '次の帳票定義は誤りがあるため、使っている共通部品が分かりません。validate で直してから、もう一度確認してください',
    ...unreadable.map(
      ({ id, version, file, reason }) => `  ${id} 第${version}版（${file}）：${reason}`,
    ),
  ];
}
