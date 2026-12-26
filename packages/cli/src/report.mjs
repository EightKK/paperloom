// 検査の結果の形と、画面・JSON への出し方。結果の JSON は CI やエージェントが読むので、項目を変えるときは
// REPORT_VERSION を上げる。
import { mkdir, writeFile } from 'node:fs/promises';
import { join, relative, sep } from 'node:path';
import { EXIT_CODES } from './errors.mjs';
import { TOOL } from './tool.mjs';

export const REPORT_VERSION = 1;

/** @typedef {import('./checks.mjs').CheckResult} CheckResult */

/**
 * @typedef {object} CheckStep 1種類の検査の結果
 * @property {'validate' | 'render' | 'test' | 'diff' | 'sample'} step 検査の種類
 * @property {'passed' | 'failed' | 'notRun' | 'notConfigured'} status 全体の結果。設定にない検査は notConfigured
 * @property {string} [reason] 実行していない理由
 * @property {{ total: number, passed: number, failed: number, notRun: number }} counts 件数。実行していないものを合格に数えない
 * @property {CheckResult[]} results 1件ごとの結果
 */

/** @typedef {{ exitCode: number, result: object }} CommandOutcome コマンドの結果 */

/**
 * コマンドの結果の出し方。JSON を出すときは標準出力に混ざらないように、人が読む文を標準エラーへ出す。
 *
 * @typedef {object} CommandOutput
 * @property {(line: string) => void} print 結果の文
 * @property {(line: string) => void} progress 進捗
 */

/** @type {Record<CheckStep['step'], string>} */
const STEP_NAMES = {
  validate: '帳票定義と印字データの検証',
  render: '描画',
  test: '期待値の検査',
  diff: '承認済みの描画結果との比較',
  sample: '自動で作った試験データの検査',
};

/** @type {Record<CheckResult['status'], string>} */
const STATUS_TEXT = { passed: 'OK  ', failed: 'NG  ', notRun: '未実行' };

/**
 * @param {CheckStep['step']} step 検査の種類
 * @param {readonly CheckResult[]} results 1件ごとの結果
 * @returns {CheckStep}
 * @example checkStep('render', results).status // 'passed'
 */
export function checkStep(step, results) {
  const count = (/** @type {CheckResult['status']} */ status) =>
    results.filter((result) => result.status === status).length;
  const counts = {
    total: results.length,
    passed: count('passed'),
    failed: count('failed'),
    notRun: count('notRun'),
  };
  const status =
    counts.failed > 0 ? 'failed' : counts.passed === counts.total ? 'passed' : 'notRun';
  return { step, status, counts, results: [...results] };
}

/**
 * 検査を1件も行わなかったときの結果。
 *
 * @param {CheckStep['step']} step 検査の種類
 * @param {'notRun' | 'notConfigured'} status
 * @param {string} reason 理由
 * @returns {CheckStep}
 * @example emptyStep('diff', 'notConfigured', '設定に baselines がありません')
 */
export function emptyStep(step, status, reason) {
  return {
    step,
    status,
    reason,
    counts: { total: 0, passed: 0, failed: 0, notRun: 0 },
    results: [],
  };
}

/**
 * 検査の結果を画面に出し、result.json に書き出して、コマンドの結果にする。
 *
 * @param {{ steps: readonly CheckStep[], directory: string, output?: string, environment?: object, exitCode?: number }} report
 *   directory は、結果に書く相対パスの起点。output は result.json を書くフォルダ
 * @param {CommandOutput} io 出し方
 * @returns {Promise<CommandOutcome>}
 * @example return finishChecks({ steps: [checkStep('render', results)], directory, output }, io)
 */
export async function finishChecks({ steps, directory, output, environment, exitCode }, io) {
  for (const step of steps) printStep(step, io);
  const isOk = steps.every(({ status }) => status === 'passed' || status === 'notConfigured');
  const result = {
    ...(environment === undefined ? {} : { environment }),
    ...(output === undefined ? {} : { output: relativePath(directory, output) }),
    steps: steps.map((step) => ({
      ...step,
      results: step.results.map((item) => publicResult(item, directory)),
    })),
  };
  const code = exitCode ?? (isOk ? EXIT_CODES.ok : EXIT_CODES.failed);
  if (output !== undefined) {
    await mkdir(output, { recursive: true });
    const text = JSON.stringify(envelope(code, result), null, 2);
    await writeFile(join(output, 'result.json'), `${text}\n`);
  }
  return { exitCode: code, result };
}

/**
 * どのコマンドの結果にも付ける項目。
 *
 * @param {number} exitCode 終了コード
 * @param {object} result コマンドごとの結果
 * @returns {object}
 * @example envelope(0, { steps: [] })
 */
export function envelope(exitCode, result) {
  return {
    reportVersion: REPORT_VERSION,
    tool: TOOL,
    ok: exitCode === EXIT_CODES.ok,
    exitCode,
    ...result,
  };
}

/**
 * @param {CheckResult & { baseline?: unknown }} result 1件の結果
 * @param {string} directory 相対パスの起点
 * @returns {CheckResult} JSON に書く形。描いた記録そのもの（baseline）は除く
 */
function publicResult(result, directory) {
  const { name, status, reason, details, notes, directory: path } = result;
  return {
    ...{ name, status, reason, details, notes },
    ...(path === undefined ? {} : { directory: relativePath(directory, path) }),
  };
}

/**
 * @param {string} from 起点
 * @param {string} path 絶対パス
 * @returns {string} / 区切りの相対パス。別の OS で読んでも同じになるようにする
 * @example relativePath('/work', '/work/output/a') // 'output/a'
 */
export function relativePath(from, path) {
  return relative(from, path).split(sep).join('/') || '.';
}

/**
 * @param {CheckStep} step 検査の結果
 * @param {CommandOutput} io 出し方
 */
function printStep({ step, status, reason, counts, results }, { print }) {
  if (reason !== undefined) {
    print(
      `${STEP_NAMES[step]}：${status === 'notConfigured' ? '設定なし' : '未実行'}（${reason}）`,
    );
    return;
  }
  const { total, passed, failed, notRun } = counts;
  print(`${STEP_NAMES[step]}：${total} 件（合格 ${passed}・不合格 ${failed}・未実行 ${notRun}）`);
  for (const item of results) {
    // 検証したファイルは多いので、問題のないものは件数だけにする（一覧は JSON にある）。
    if (step === 'validate' && item.status === 'passed' && item.details === undefined) continue;
    print(`  ${STATUS_TEXT[item.status]} ${item.name}${item.reason ? `：${item.reason}` : ''}`);
    for (const line of item.details ?? []) print(`       ${line}`);
    for (const line of item.notes ?? []) print(`       注意 ${line}`);
  }
}
