// 描画結果のフォルダどうしの比較。描画はしないので、Chrome も Java も使わない。
import { readdir, stat } from 'node:fs/promises';
import { basename, join } from 'node:path';
import { changePlanSchema } from '@paperloom/testing';
import { comparePair } from '../checks.mjs';
import { readJsonFile } from '../config.mjs';
import { SettingsError } from '../errors.mjs';
import { parseCommandArguments, resolveArgumentPath, UsageError } from '../lib/arguments.mjs';
import { foldersOverlap } from '../lib/folders.mjs';
import { checkStep, finishChecks } from '../report.mjs';

const OPTIONS = /** @type {const} */ ({
  baseline: { type: 'string' },
  candidate: { type: 'string' },
  only: { type: 'string', multiple: true },
  plan: { type: 'string' },
});

/** @typedef {import('../checks.mjs').BaselinePair} BaselinePair */
/** @typedef {import('@paperloom/testing').ChangePlan} ChangePlan */

/**
 * 描画結果のフォルダ。1つの組のフォルダそのものか、組のフォルダを並べたフォルダを受け付ける。
 *
 * @param {string} root 指定されたフォルダ
 * @returns {Promise<Map<string, string>>} 組の名前とフォルダ
 */
async function resultFolders(root) {
  if (!(await stat(root).catch(() => undefined))?.isDirectory()) {
    throw new SettingsError(`フォルダがありません：${root}`);
  }
  if (await isResult(root)) return new Map([[basename(root), root]]);
  const entries = await readdir(root, { withFileTypes: true });
  /** @type {Map<string, string>} */
  const folders = new Map();
  for (const entry of entries.filter((item) => item.isDirectory())) {
    const folder = join(root, entry.name);
    if (await isResult(folder)) folders.set(entry.name, folder);
  }
  return folders;
}

/** @param {string} folder */
async function isResult(folder) {
  return (await stat(join(folder, 'baseline.json')).catch(() => undefined)) !== undefined;
}

/**
 * どちらか一方にしかない組も比べる対象にし、不合格として知らせる。
 *
 * @param {string} baseline 承認済みの描画結果のフォルダ
 * @param {string} candidate 今の描画結果のフォルダ
 * @param {readonly string[]} only 組の名前（空ならすべて）
 * @returns {Promise<BaselinePair[]>}
 */
async function pairsOf(baseline, candidate, only) {
  const [before, after] = [await resultFolders(baseline), await resultFolders(candidate)];
  if (after.size === 0) throw new SettingsError(`描画結果がありません：${candidate}`);
  const isSingle = (await isResult(baseline)) && (await isResult(candidate));
  if (isSingle) return [{ name: basename(candidate), approved: baseline, candidate }];
  const names = [...new Set([...before.keys(), ...after.keys()])].sort();
  const unknown = only.filter((name) => !names.includes(name));
  if (unknown.length > 0)
    throw new SettingsError(`--only に合う組がありません：${unknown.join('、')}`);
  return names
    .filter((name) => only.length === 0 || only.includes(name))
    .map((name) => ({
      name,
      approved: before.get(name) ?? join(baseline, name),
      candidate: after.get(name) ?? join(candidate, name),
    }));
}

/**
 * @param {string} file 変更許可ファイル
 * @returns {Promise<ChangePlan>}
 */
async function readPlan(file) {
  const parsed = changePlanSchema.safeParse(await readJsonFile(file, '変更許可ファイル'));
  if (parsed.success) return parsed.data;
  const problems = parsed.error.issues.map(
    ({ path, message }) => `  /${path.join('/')} ${message}`,
  );
  throw new SettingsError(
    `変更許可ファイル ${file} の形が正しくありません\n${problems.join('\n')}`,
  );
}

/**
 * 変更許可ファイルが指す、変更前と変更後の組。
 *
 * @param {ChangePlan} plan 変更許可
 * @param {string} baseline 承認済みの描画結果のフォルダ
 * @param {string} candidate 今の描画結果のフォルダ
 * @returns {Promise<BaselinePair>}
 */
async function plannedPair(plan, baseline, candidate) {
  const { form, fromVersion, toVersion, dataset, datasetAfter = dataset } = plan;
  const names = [`${form}-v${fromVersion}-${dataset}`, `${form}-v${toVersion}-${datasetAfter}`];
  const folders = [
    (await resultFolders(baseline)).get(names[0] ?? ''),
    (await resultFolders(candidate)).get(names[1] ?? ''),
  ];
  const [approved, current] = folders;
  if (approved === undefined || current === undefined) {
    const missing = names.filter((_, index) => folders[index] === undefined);
    throw new SettingsError(`変更許可ファイルが指す描画結果がありません：${missing.join('、')}`);
  }
  return { name: names[1] ?? '', approved, candidate: current };
}

/** @type {import('../main.mjs').Command} */
export const diff = {
  usage:
    'paperloom diff --baseline <フォルダ> --candidate <フォルダ> [--only <組の名前>]... [--plan <変更許可ファイル>] [--json]',
  async run(argv, io) {
    const { values } = parseCommandArguments(argv, OPTIONS, 0);
    if (values.baseline === undefined || values.candidate === undefined) {
      throw new UsageError('--baseline と --candidate を指定してください');
    }
    if (values.plan !== undefined && values.only !== undefined) {
      throw new UsageError(
        '--plan と --only は、同時に指定できません（比べる組は変更許可ファイルで決まります）',
      );
    }
    const [baseline, candidate] = [values.baseline, values.candidate].map((path) =>
      resolveArgumentPath(path),
    );
    if (baseline === undefined || candidate === undefined) throw new UsageError(this.usage);
    if (await foldersOverlap(baseline, candidate)) {
      throw new UsageError(
        '--baseline と --candidate には、互いに含まれない、別のフォルダを指定してください',
      );
    }
    const plan =
      values.plan === undefined ? undefined : await readPlan(resolveArgumentPath(values.plan));
    const pairs =
      plan === undefined
        ? await pairsOf(baseline, candidate, values.only ?? [])
        : [await plannedPair(plan, baseline, candidate)];
    const results = [];
    for (const pair of pairs) results.push(await comparePair(pair, plan));
    const directory = resolveArgumentPath('.');
    return finishChecks({ steps: [checkStep('diff', results)], directory }, io);
  },
};
