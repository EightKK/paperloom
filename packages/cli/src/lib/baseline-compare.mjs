// 承認済みの基準と、今の描画結果を比べる。条件（データ・画像・書体）、帳票定義、描画の記録、ページ画像の順に比べる。
import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { compareChanges, formatChangeFinding } from '@paperloom/testing';
import { conditionProblems, readPageImage } from './baselines.mjs';
import { encodePng, markDifferences } from './color-image.mjs';
import { toAreaMm } from './diff-areas.mjs';
import { findUnexpectedDifferences } from './masked-compare.mjs';

/** @typedef {import('./baselines.mjs').Baseline} Baseline */
/** @typedef {import('@paperloom/testing').ChangePlan} ChangePlan */

/**
 * @typedef {object} ImageDifference ページ画像の違い
 * @property {number} page 何ページ目か（1 から）
 * @property {'size' | 'image'} kind 用紙の大きさか、見た目か
 * @property {import('./diff-areas.mjs').AreaMm[]} areas 違うところ
 */

/**
 * @typedef {object} BaselineComparison 比べた結果
 * @property {string[]} problems 条件の違い・変更許可の誤り。1つでもあれば不合格
 * @property {import('@paperloom/testing').ChangeFinding[]} findings 定義と記録の違い（許したものを含む）
 * @property {ImageDifference[]} images 許した部品のほかの、ページ画像の違い
 * @property {string[]} notes 合否に関わらない知らせ（環境の版の違い・使わなかった許可）
 * @property {boolean} ok 合格か
 */

/**
 * @param {Baseline} approved 承認済みの基準
 * @param {Baseline} current 今の描画結果。違うところに印を付けた画像を、このフォルダに書き出す
 * @param {ChangePlan} [plan] 変えてよいところ。省略すると、違いをすべて不合格にする
 * @returns {Promise<BaselineComparison>}
 * @example const { ok, findings } = await compareWithBaseline(approved, current)
 */
export async function compareWithBaseline(approved, current, plan) {
  const compared = compareChanges(approved, current, plan);
  const images = await compareImages(approved, current, compared);
  const problems = [
    ...rendererProblems(approved, current),
    ...conditionProblemsFor(approved, current, plan),
    ...pageCountProblem(approved, current, plan),
    ...compared.problems,
  ];
  const isExpected = compared.findings.every(({ isAllowed }) => isAllowed) && images.length === 0;
  return {
    problems,
    findings: [...compared.findings],
    images,
    notes: [
      ...environmentNotes(approved, current),
      ...compared.unusedAllowances.map(unusedNote),
      ...unmeasuredNotes(current, compared, images),
    ],
    ok: problems.length === 0 && isExpected,
  };
}

/**
 * 描画の種類が違うと、記録が片方にしかないまま合格になるか、別の描画の画像を比べてしまう。
 *
 * @param {Baseline} approved
 * @param {Baseline} current
 * @returns {string[]}
 */
function rendererProblems(approved, current) {
  const [before, after] = [approved, current].map(({ info }) =>
    [...info.renderers.traces].sort().join('・'),
  );
  return before === after
    ? []
    : [`使う描画（renderers）が、承認したときと違います：${before} → ${after}`];
}

/**
 * ページ数の違い。流し込みの帳票をブラウザだけで描くと、記録にページ数がないので、PDF から数えた値を比べる。
 *
 * @param {Baseline} approved
 * @param {Baseline} current
 * @param {ChangePlan | undefined} plan
 * @returns {string[]}
 */
function pageCountProblem(approved, current, plan) {
  const [before, after] = [approved.info.pages, current.info.pages];
  if (before === after || plan?.allowPageCountChange === true) return [];
  return [`ページ数が、承認したときと違います：${before} → ${after}`];
}

/**
 * 許した部品の位置を測れず、画像から除けなかったことの知らせ。許した変更なのに不合格になる理由が分かるようにする。
 *
 * @param {Baseline} current
 * @param {import('@paperloom/testing').ChangeComparison} compared
 * @param {readonly ImageDifference[]} images
 * @returns {string[]}
 */
function unmeasuredNotes({ info, definition }, { findings }, images) {
  const isUnmeasured = info.renderers.images === 'browser' && definition.pagination.mode === 'flow';
  const hasAllowed = findings.some(({ isAllowed }) => isAllowed);
  if (!isUnmeasured || !hasAllowed || images.length === 0) return [];
  return [
    '内容に応じて改ページする帳票は、ブラウザだけでは部品の位置を測れないため、許した部品も含めて画像を比べました（設定の renderers に java を加えると、許した部品を除いて比べます）',
  ];
}

/**
 * @param {Baseline} approved
 * @param {Baseline} current
 * @param {ChangePlan | undefined} plan
 * @returns {string[]}
 */
function conditionProblemsFor(approved, current, plan) {
  const [before, after] = [approved.info.conditions, current.info.conditions];
  if (plan === undefined) return conditionProblems(before, after);
  // 新しい版で足した・使わなくなった画像は、部品の違いとして比べる。両方が使う画像の中身だけを確かめる。
  const shared = Object.keys(before.images).filter((name) => name in after.images);
  const only = (/** @type {Record<string, string>} */ images) =>
    Object.fromEntries(shared.map((name) => [name, images[name] ?? '']));
  return conditionProblems(
    { ...before, images: only(before.images) },
    {
      ...after,
      images: only(after.images),
      data: plan.datasetAfter === undefined ? after.data : before.data,
    },
  );
}

/**
 * @param {Baseline} approved
 * @param {Baseline} current
 * @param {import('@paperloom/testing').ChangeComparison} compared
 * @returns {Promise<ImageDifference[]>}
 */
async function compareImages(approved, current, { allowedRegions, protectedRegions }) {
  /** @type {ImageDifference[]} */
  const differences = [];
  // ページ数の違いは、別に知らせる（pageCountProblem）。両方にあるページだけを比べる。
  const pages = Math.min(approved.info.pages, current.info.pages);
  for (let page = 1; page <= pages; page += 1) {
    const before = await readPageImage(approved, page);
    const after = await readPageImage(current, page);
    if (before.width !== after.width || before.height !== after.height) {
      differences.push({ page, kind: 'size', areas: [] });
      continue;
    }
    const { dpi } = current.info.conditions;
    const onPage = (/** @type {{ page: number }} */ region) => region.page === page;
    const areas = findUnexpectedDifferences(before, after, dpi, {
      allowed: allowedRegions.filter(onPage),
      protectedRegions: protectedRegions.filter(onPage),
    });
    if (areas.length === 0) continue;
    differences.push({ page, kind: 'image', areas: areas.map((area) => toAreaMm(area, dpi)) });
    const file = join(current.directory, `page-${page}-diff.png`);
    await writeFile(file, encodePng(markDifferences(before, after)));
  }
  return differences;
}

/**
 * 版の違いだけでは不合格にしない。結果が同じなら問題はなく、違ったときに原因の見当を付けるために知らせる。
 *
 * @param {Baseline} approved
 * @param {Baseline} current
 * @returns {string[]}
 */
function environmentNotes(approved, current) {
  const [before, after] = [approved.info.environment, current.info.environment];
  /** @type {(keyof typeof before)[]} */
  const names = ['chrome', 'java', 'poppler'];
  return names
    .filter((name) => before[name] !== after[name])
    .map((name) => `${name} の版が、承認したときと違います：${before[name]} → ${after[name]}`);
}

/** @param {import('@paperloom/testing').ChangeAllowance} allowance */
function unusedNote({ operation, id, part = '', path }) {
  return `使わなかった許可があります：${operation} ${id === undefined ? path : `${id}${part}`}`;
}

/** 1つの組で並べる違いの数の上限。すべては result.json に残す。 */
const MAX_REPORTED = 20;

/**
 * 結果を、画面に出す行にする。
 *
 * @param {BaselineComparison} comparison 比べた結果
 * @returns {string[]}
 * @example describeComparison(comparison).forEach((line) => console.log(line))
 */
export function describeComparison({ problems, findings, images, notes }) {
  const unexpected = [
    ...problems,
    ...findings.filter(({ isAllowed }) => !isAllowed).map(formatChangeFinding),
    ...images.map(imageText),
  ];
  const rest = unexpected.length - MAX_REPORTED;
  const allowed = findings.filter(({ isAllowed }) => isAllowed).map(formatChangeFinding);
  return [
    ...unexpected.slice(0, MAX_REPORTED).map((line) => `違い ${line}`),
    ...(rest > 0 ? [`違い ほか ${rest} 件（すべては result.json）`] : []),
    ...allowed.slice(0, MAX_REPORTED).map((line) => `許可 ${line}`),
    ...notes.map((line) => `注意 ${line}`),
  ];
}

/** @param {ImageDifference} difference */
function imageText({ page, kind, areas }) {
  if (kind === 'size') return `画像 ${page}ページ：用紙の大きさが違います`;
  const places = areas
    .slice(0, 3)
    .map(
      ({ xMm, yMm, widthMm, heightMm }) => `左${xMm}・上${yMm}・幅${widthMm}・高さ${heightMm}mm`,
    );
  return `画像 ${page}ページ：許していないところが ${areas.length} か所違います（${places.join('、')}${areas.length > 3 ? ' ほか' : ''}。page-${page}-diff.png）`;
}
