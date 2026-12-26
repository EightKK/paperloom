// 帳票作成の手順書（SKILL）の練習課題を準備し、AI が作業した結果を判定する。課題は test/skill-tasks にある。
// Claude Code でも Codex でも、同じ課題と同じ判定を使う。
//
// 使い方：npm run pack:cli の後に
//   npm run skill-task -- prepare <create|update|review> <空のフォルダ>   作業フォルダを作る
//   npm run skill-task -- check <create|update|review> <フォルダ>         作業の結果を判定する
//   npm run skill-task -- self-test [課題]                                解答例が合格し、作業前と不正な変更が不合格になることを確かめる
//   --fonts <フォルダ>  Java が使う書体（TTF）。既定は環境変数 PAPERLOOM_FONTS、なければ fonts
// 前もって必要なもの：Java 21、Chrome、poppler、書体。playwright-core を npm から取得する
// 終了コード：0 合格、1 不合格、2 引数の誤り
import { appendFile, mkdir, mkdtemp, readdir, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import {
  parseCommandArguments,
  resolveArgumentPath,
  runCommand,
  UsageError,
} from '../../packages/cli/src/lib/arguments.mjs';
import { fontDirectoryOf } from '../lib/java-library.mjs';
import { applySolution, checkTask, prepareTask, TASKS } from '../lib/skill-tasks.mjs';

const USAGE =
  '使い方：npm run skill-task -- <prepare|check> <create|update|review> <フォルダ> [--fonts <フォルダ>]\n' +
  '        npm run skill-task -- self-test [課題] [--fonts <フォルダ>]';
const PROMPT = 'TASK.md を読んで、課題を行ってください。';

/** @typedef {import('../lib/skill-tasks.mjs').TaskName} TaskName */

/**
 * @param {string | undefined} name 引数
 * @returns {TaskName}
 */
function taskNameOf(name) {
  if (name === undefined || !Object.hasOwn(TASKS, name)) {
    throw new UsageError(`課題は ${Object.keys(TASKS).join('・')} のどれかを指定してください`);
  }
  return /** @type {TaskName} */ (name);
}

/**
 * @param {TaskName} task
 * @param {string} directory
 * @param {string} fonts
 */
async function prepare(task, directory, fonts) {
  await mkdir(directory, { recursive: true });
  if ((await readdir(directory)).length > 0) {
    throw new UsageError(`空のフォルダを指定してください：${directory}`);
  }
  const project = await prepareTask(task, directory, fonts);
  console.log(`作業フォルダを作りました：${project}`);
  console.log(`このフォルダで AI を起動し、「${PROMPT}」と依頼してください。`);
  return 0;
}

/**
 * @param {string} title
 * @param {readonly string[]} problems 不合格の理由
 */
function report(title, problems) {
  console.log(`${problems.length === 0 ? '合格' : '不合格'} ${title}`);
  for (const problem of problems) console.log(problem.replace(/^/gm, '  '));
  return problems.length === 0;
}

/**
 * 判定そのものの確認。
 *
 * @param {TaskName} task
 * @param {string} fonts
 * @returns {Promise<boolean>} 期待どおりか
 */
async function selfTest(task, fonts) {
  const directory = await mkdtemp(join(tmpdir(), 'paperloom-skill-task-'));
  try {
    const project = await prepareTask(task, directory, fonts);
    const untouched = await checkTask(task, directory, fonts);
    await applySolution(task, directory);
    const solved = await checkTask(task, directory, fonts);
    // 期待値を書き換えて合格にする作業を、見逃さないこと。
    await appendFile(join(project, 'forms/tests/part-tag-v1.json'), '\n');
    const tampered = await checkTask(task, directory, fonts);
    report(`${task}：解答例`, solved);
    const isOk = untouched.length > 0 && solved.length === 0 && tampered.length === 1;
    console.log(`${isOk ? 'OK' : 'NG'}   ${task}（作業前と、期待値の書き換えは不合格になる）`);
    return isOk;
  } finally {
    await rm(directory, { recursive: true, force: true });
  }
}

await runCommand(USAGE, async () => {
  const options = /** @type {const} */ ({ fonts: { type: 'string' } });
  const { values, positionals } = parseCommandArguments(process.argv.slice(2), options, 3);
  const fonts = fontDirectoryOf(values.fonts);
  const [command, name, folder] = positionals;
  if (command === 'self-test' && folder === undefined) {
    const tasks = name === undefined ? Object.keys(TASKS) : [name];
    const results = [];
    for (const task of tasks) results.push(await selfTest(taskNameOf(task), fonts));
    return results.every(Boolean) ? 0 : 1;
  }
  if ((command !== 'prepare' && command !== 'check') || folder === undefined) {
    throw new UsageError('prepare か check に、課題の名前とフォルダを付けてください');
  }
  const task = taskNameOf(name);
  const directory = resolveArgumentPath(folder);
  if (command === 'prepare') return prepare(task, directory, fonts);
  return report(task, await checkTask(task, directory, fonts)) ? 0 : 1;
});
