// 承認済みの基準（samples/baselines）の、git の中の更新を調べ、別の時点の基準を取り出す。基準の更新は比較では失敗にならないので、
// プルリクエストを確認する人が見落とさないように知らせる。
import { spawnSync } from 'node:child_process';
import { mkdir, rm } from 'node:fs/promises';
import { join, relative } from 'node:path';
import { commandFailureOf } from '../../packages/cli/src/lib/command-failure.mjs';

/** 承認済みの基準の置き場（リポジトリの最上位から）。git の中の場所にも使うので、/ で区切る。 */
export const BASELINE_PATH = 'samples/baselines';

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
 * git のブランチかコミットにある、承認済みの基準を取り出す。プルリクエストで、変更する側の基準ではなく、
 * 取り込む先の基準と比べるために使う。
 *
 * @param {string} root リポジトリの最上位
 * @param {string} reference ブランチかコミット（origin/main など）
 * @param {string} temporary 取り出すフォルダ。先に空にする
 * @returns {Promise<string>} 基準の置き場
 * @throws {Error} git か tar が失敗したとき（その参照に基準がないときを含む）
 * @example await extractBaselines(root, 'origin/main', 'output/baselines/.base')
 */
export async function extractBaselines(root, reference, temporary) {
  await rm(temporary, { recursive: true, force: true });
  await mkdir(temporary, { recursive: true });
  const archive = relative(root, join(temporary, 'baselines.tar'));
  // 「-」で始まる名前を git がオプションと読まないよう、参照を確かめてから使う。
  const commit = run(root, 'git', [
    'rev-parse',
    '--verify',
    '--end-of-options',
    `${reference}^{commit}`,
  ]);
  run(root, 'git', [
    'archive',
    '--format=tar',
    `--output=${archive}`,
    commit.trim(),
    BASELINE_PATH,
  ]);
  // tar の種類によっては「C:」をサーバ名と読むので、相対パスで渡す。
  run(temporary, 'tar', ['-xf', 'baselines.tar']);
  return join(temporary, BASELINE_PATH);
}

/**
 * @param {string} cwd 作業フォルダ
 * @param {string} command コマンド
 * @param {string[]} args 引数
 * @returns {string} 標準出力
 */
function run(cwd, command, args) {
  const result = spawnSync(command, args, { cwd, encoding: 'utf8' });
  const failure = commandFailureOf(result);
  if (failure !== undefined) {
    throw new Error(`${command} ${args[0]} が失敗しました：${failure.reason}`);
  }
  return result.stdout;
}
