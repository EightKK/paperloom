// 承認済みの基準（samples/baselines）の、更新と過不足を調べる。基準の更新は比較では失敗にならないので、
// プルリクエストを確認する人が見落とさないように知らせる。
import { spawnSync } from 'node:child_process';
import { readdir } from 'node:fs/promises';
import { BASELINE_PATH } from './baselines.mjs';
import { commandFailureOf } from './command-failure.mjs';

/**
 * @typedef {object} BaselineUpdate 更新された基準1組
 * @property {string} name 組の名前（itemLabel-v2-batch）
 * @property {'追加' | '変更' | '削除'} kind 更新の種類
 */

/**
 * git の2つの時点の間で、更新された基準を調べる。
 *
 * @param {string} root リポジトリの最上位
 * @param {string} reference 比べる元のブランチかコミット。今のコミット（HEAD）と比べる
 * @returns {BaselineUpdate[]} 名前の順。なければ空
 * @throws {Error} git が失敗したとき（ない参照を含む）
 * @example listBaselineUpdates(root, 'origin/main') // [{ name: 'itemLabel-v3-batch', kind: '追加' }]
 */
export function listBaselineUpdates(root, reference) {
  // 名前の変更は、削除と追加として数える（別の組の基準になるため）。
  const args = ['diff', '--name-status', '--no-renames', '-z', '--end-of-options'];
  const range = [reference, 'HEAD', '--', BASELINE_PATH];
  const result = spawnSync('git', [...args, ...range], { cwd: root, encoding: 'utf8' });
  const failure = commandFailureOf(result);
  if (failure !== undefined) throw new Error(`git diff が失敗しました：${failure.reason}`);
  return updatesOf(result.stdout.split('\0'));
}

/**
 * @param {readonly string[]} fields 状態とパスが交互に並んだもの（git diff --name-status -z の出力）
 * @returns {BaselineUpdate[]}
 */
function updatesOf(fields) {
  /** @type {Map<string, BaselineUpdate['kind']>} */
  const kinds = new Map();
  for (let index = 0; index + 1 < fields.length; index += 2) {
    const [status, path = ''] = fields.slice(index, index + 2);
    const [name = '', file] = path.slice(BASELINE_PATH.length + 1).split('/');
    // baseline.json は、どの基準にも必ずある。これが増減したときだけ、組ごとの追加・削除とみなす。
    const isWhole = file === 'baseline.json' && status !== 'M';
    if (isWhole) kinds.set(name, status === 'A' ? '追加' : '削除');
    else if (!kinds.has(name)) kinds.set(name, '変更');
  }
  return [...kinds]
    .map(([name, kind]) => ({ name, kind }))
    .sort((a, b) => (a.name < b.name ? -1 : 1));
}

/**
 * 帳票の一覧にない基準。一覧から帳票を外すと比べられなくなるのに、すべて合格と表示されるのを防ぐ。
 *
 * @param {string} directory 基準の置き場
 * @param {readonly string[]} names 帳票の一覧にある、すべての組の名前
 * @returns {Promise<string[]>} 一覧にない組の名前。置き場がなければ空
 * @example await unlistedBaselines('samples/baselines', names)
 */
export async function unlistedBaselines(directory, names) {
  /** @type {import('node:fs').Dirent[]} */
  let entries;
  try {
    entries = await readdir(directory, { withFileTypes: true });
  } catch (error) {
    if (error instanceof Error && 'code' in error && error.code === 'ENOENT') return [];
    throw error;
  }
  const folders = entries.filter((entry) => entry.isDirectory()).map(({ name }) => name);
  return folders.filter((name) => !names.includes(name)).sort();
}
