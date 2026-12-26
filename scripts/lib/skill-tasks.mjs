// 帳票の作成・修正・レビューの練習課題（test/skill-tasks）の、作業フォルダの準備と判定。
// 判定は作業フォルダの CLI ではなく、このリポジトリの CLI と、課題の judge にある期待値・変更許可で行う。
// 作業フォルダの中のものを使うと、AI が検査を緩めたことに気付けないため。
import { spawnSync } from 'node:child_process';
import { cp, mkdir, mkdtemp, readFile, rm, stat, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { isDeepStrictEqual } from 'node:util';
import { installCli } from './cli-install.mjs';
import { catalogProblems, fileProblems, hashFiles, reviewProblems } from './skill-task-files.mjs';

const TASKS_DIRECTORY = fileURLToPath(new URL('../../test/skill-tasks/', import.meta.url));
const CLI = fileURLToPath(new URL('../../packages/cli/src/paperloom.mjs', import.meta.url));
const SKILL = 'skills/paperloom-form-authoring';
/** Claude Code と Codex が、リポジトリの中の手順書を探すフォルダ。 */
const AGENT_DIRECTORIES = ['.claude', '.agents'];

/** 課題の名前と、判定する帳票。 */
export const TASKS = /** @type {const} */ ({
  create: { form: 'shelfLabel' },
  update: { form: 'partTag' },
  review: { form: 'partTag' },
});

/** @typedef {keyof typeof TASKS} TaskName */

/**
 * 課題のファイルのうち、あるものだけを重ねる。
 *
 * @param {string} source test/skill-tasks からの相対パス
 * @param {string} target 写す先
 */
async function overlay(source, target) {
  const directory = join(TASKS_DIRECTORY, source);
  if ((await stat(directory).catch(() => undefined)) === undefined) return;
  await cp(directory, target, { recursive: true });
}

/**
 * @param {string} cwd 作業フォルダ
 * @param {readonly string[]} args CLI の引数
 * @returns {{ status: number | null, json: any, message: string }}
 */
function runCli(cwd, args) {
  // npm から動かすと INIT_CWD が残り、相対パスの起点が作業フォルダにならない。
  const env = { ...process.env, INIT_CWD: undefined };
  const options = { cwd, env, encoding: /** @type {const} */ ('utf8'), maxBuffer: 1 << 26 };
  const result = spawnSync(process.execPath, [CLI, ...args, '--json'], options);
  /** @type {any} */
  let json;
  try {
    json = JSON.parse(result.stdout);
  } catch {
    json = undefined;
  }
  return { status: result.status, json, message: result.stderr };
}

/**
 * 課題の作業フォルダを作る。directory/project を AI に渡す。
 *
 * @param {TaskName} task 課題
 * @param {string} directory 空のフォルダ
 * @param {string} fonts 書体のフォルダ
 * @returns {Promise<string>} AI に渡すフォルダ
 * @example await prepareTask('update', '/tmp/task', 'fonts')
 */
export async function prepareTask(task, directory, fonts) {
  const project = join(directory, 'project');
  await mkdir(project, { recursive: true });
  await installCli(project, 'skill-task');
  await overlay('base', project);
  const config = { catalog: 'forms/catalog.json', tests: 'forms/tests', fonts };
  await writeJson(join(project, 'paperloom.config.json'), {
    ...config,
    baselines: 'forms/approved',
  });
  // 第1版を、人が承認した状態にする。課題のファイルを重ねる前に行い、誤りを仕込んだ版を承認しない。
  for (const args of [['render'], ['approve', '--all']]) {
    const { status, message } = runCli(project, args);
    if (status !== 0) throw new Error(`第1版の描画結果を用意できませんでした：${message}`);
  }
  await rm(join(project, 'output'), { recursive: true });
  await overlay(`${task}/forms`, join(project, 'forms'));
  await cp(join(TASKS_DIRECTORY, task, 'TASK.md'), join(project, 'TASK.md'));
  for (const name of AGENT_DIRECTORIES) {
    const packaged = join(project, 'node_modules/@paperloom/cli/dist', SKILL);
    await cp(packaged, join(project, name, SKILL), { recursive: true });
  }
  const catalog = await readJson(join(project, 'forms/catalog.json'));
  await writeJson(join(directory, 'record.json'), {
    ...{ task, forms: catalog.forms, files: await hashFiles(project) },
  });
  return project;
}

/**
 * 作業の結果を判定する。
 *
 * @param {TaskName} task 課題
 * @param {string} directory prepareTask に渡したフォルダ
 * @param {string} fonts 書体のフォルダ
 * @returns {Promise<string[]>} 不合格の理由。合格なら空
 * @example await checkTask('update', '/tmp/task', 'fonts') // []
 */
export async function checkTask(task, directory, fonts) {
  const project = join(directory, 'project');
  const record = await readJson(join(directory, 'record.json'));
  if (record.task !== task) return [`このフォルダは、課題 ${record.task} のものです`];
  const problems = fileProblems(record.files, await hashFiles(project), task === 'review');
  if (task === 'review') return [...problems, ...(await judgeReview(project))];
  const { forms } = await readJson(join(project, 'forms/catalog.json'));
  problems.push(...catalogProblems(record.forms, forms));
  const output = await mkdtemp(join(tmpdir(), 'paperloom-skill-task-'));
  try {
    return [...problems, ...(await judgeForm(task, { project, output, fonts, forms }))];
  } finally {
    await rm(output, { recursive: true, force: true });
  }
}

/** @param {string} project */
async function judgeReview(project) {
  const review = await readJson(join(project, 'review.json')).catch(() => undefined);
  if (review === undefined) return ['review.json がないか、JSON として読めません'];
  return reviewProblems(
    review,
    await readJson(join(TASKS_DIRECTORY, 'review/judge/expected.json')),
  );
}

/**
 * @typedef {object} JudgeContext
 * @property {string} project AI が作業したフォルダ
 * @property {string} output 描画結果を書き出すフォルダ
 * @property {string} fonts 書体のフォルダ
 * @property {import('./skill-task-files.mjs').CatalogForm[]} forms 作業の後の帳票の一覧
 */

/**
 * 課題の期待値・試験データ・変更許可で、作った版を検査する。
 *
 * @param {'create' | 'update'} task
 * @param {JudgeContext} context
 * @returns {Promise<string[]>}
 */
async function judgeForm(task, { project, output, fonts, forms }) {
  const judge = join(TASKS_DIRECTORY, task, 'judge');
  const { form } = TASKS[task];
  const latest = forms
    .find(({ id }) => id === form)
    ?.versions.toSorted(byVersion)
    .at(-1);
  if (latest === undefined) return [`帳票の一覧に ${form} がありません`];
  const config = join(output, 'paperloom.config.json');
  const catalog = join(project, 'forms/catalog.json');
  const rendered = join(output, 'rendered');
  await writeJson(config, { catalog, tests: join(judge, 'tests'), fonts, output: rendered });
  const definition = join(project, 'forms', latest.file);
  const checks = [
    ['validate', definition, '--lint', '--dpi', '203', '--monochrome'],
    ['test', '--config', config, '--only', form],
    ['sample-test', '--config', config, '--only', form, '--out', join(output, 'samples')],
  ];
  if (task === 'update') {
    const folders = ['--baseline', join(project, 'forms/approved'), '--candidate', rendered];
    checks.push(['diff', ...folders, '--plan', join(judge, 'plan.json')]);
  }
  const problems = checks.flatMap((args) => checkProblems(project, args));
  if (task === 'update') return problems;
  const { inputs } = await readJson(definition);
  return [...problems, ...inputProblems(inputs, await readJson(join(judge, 'inputs.json')))];
}

/**
 * @param {string} project
 * @param {readonly string[]} args
 * @returns {string[]}
 */
function checkProblems(project, args) {
  const { status, json, message } = runCli(project, args);
  // 点検の警告は終了コードに表れないので、件数を調べる。
  const warnings = args.includes('--lint') ? countIssues(json) : 0;
  if (status === 0 && warnings === 0) return [];
  return [`${args[0]} が不合格です（終了コード ${status}）\n${message.trim()}`];
}

/** @param {any} json validate の結果 */
function countIssues(json) {
  const files = /** @type {{ issues: unknown[] }[]} */ (json?.files ?? []);
  return files.reduce((sum, { issues }) => sum + issues.length, 0);
}

/**
 * 依頼された上限を緩めたり消したりすると、文字のはみ出しの検査を避けられるので、上限も比べる。
 *
 * @param {any} actual AI が書いた inputs
 * @param {any} expected 依頼どおりの inputs
 * @returns {string[]}
 * @example inputProblems(definition.inputs, expected)
 */
export function inputProblems(actual, expected) {
  return Object.entries(expected.values).flatMap(([name, { type, required, maxLength, max }]) => {
    const field = actual?.values?.[name] ?? {};
    const isSame = isDeepStrictEqual(
      [field.type, field.required, field.maxLength, field.max],
      [type, required, maxLength, max],
    );
    return isSame ? [] : [`inputs の ${name} の型・必須・上限が、依頼と違います`];
  });
}

/**
 * 課題の解答例を、作業フォルダに重ねる。判定が正しい結果を合格にすることの確認に使う。
 *
 * @param {TaskName} task 課題
 * @param {string} directory prepareTask に渡したフォルダ
 * @example await applySolution('update', '/tmp/task')
 */
export async function applySolution(task, directory) {
  await overlay(`${task}/solution`, join(directory, 'project'));
}

/** @param {{ version: number }} a @param {{ version: number }} b */
function byVersion(a, b) {
  return a.version - b.version;
}

/** @param {string} file @returns {Promise<any>} */
async function readJson(file) {
  return JSON.parse(await readFile(file, 'utf8'));
}

/** @param {string} file @param {unknown} value */
async function writeJson(file, value) {
  await writeFile(file, `${JSON.stringify(value, null, 2)}\n`);
}
