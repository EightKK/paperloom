// 承認済みの描画結果（基準）の読み書き。帳票の版と試し刷りのデータの組ごとに、フォルダを1つ作る。
//   baseline.json：何から・どの条件で描いたか、definition.json：描いた帳票定義（派生定義は重ねた後）、
//   browser.trace.json・java.trace.json：描画の記録、page-1.png など：Java で描いたページの画像
import { createHash } from 'node:crypto';
import { access, cp, mkdir, readdir, readFile, rename, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { renderTraceSchema } from '@paperloom/core';
import { foldersOverlap } from './folders.mjs';
import { decodePng } from './png.mjs';

/** baseline.json の形の版。 */
const BASELINE_VERSION = 1;

/** @typedef {import('@paperloom/core').FormDefinition} FormDefinition */
/** @typedef {import('@paperloom/core').RenderTrace} RenderTrace */

/**
 * @typedef {object} BaselineConditions 描く元になったものと、比べ方。違えば、結果を比べても原因が分からない
 * @property {string} data 印字データのハッシュ
 * @property {Record<string, string>} images 画像のファイルとハッシュ
 * @property {string} fonts 書体（TTF）をまとめたハッシュ
 * @property {number} dpi ページ画像の解像度
 */

/**
 * @typedef {object} BaselineInfo baseline.json の中身
 * @property {number} baselineVersion この形の版
 * @property {string} form 帳票の id
 * @property {number} version 帳票定義の版
 * @property {string} dataset 試し刷りのデータの id
 * @property {{ widthMm: number, heightMm: number, marginMm: number }} paper 用紙
 * @property {number} pages ページ数
 * @property {{ traces: string[], images: string }} renderers 記録を取った描画と、画像にした描画
 * @property {string} definition 描いた帳票定義のハッシュ
 * @property {BaselineConditions} conditions
 * @property {{ chrome: string, java: string, poppler: string }} environment 描いた環境の版
 */

/**
 * @typedef {object} Baseline 描画結果1つ
 * @property {BaselineInfo} info
 * @property {FormDefinition} definition 描いた帳票定義
 * @property {RenderTrace[]} traces ブラウザと Java の記録
 * @property {string} directory ページ画像のあるフォルダ
 */

/**
 * @param {string | Buffer} content 中身
 * @returns {string} SHA-256
 * @example sha256Of('a')
 */
export function sha256Of(content) {
  return createHash('sha256').update(content).digest('hex');
}

/**
 * 描画結果をフォルダに書き出す。前の結果が混ざらないよう、先に空にする。ページ画像は、呼び出し側がこの後に書く。
 *
 * @param {string} directory 書き出すフォルダ
 * @param {Omit<BaselineInfo, 'baselineVersion' | 'definition' | 'renderers'>} info
 * @param {FormDefinition} definition 描いた帳票定義
 * @param {readonly RenderTrace[]} traces 描画の記録
 */
export async function writeBaseline(directory, info, definition, traces) {
  const definitionText = `${JSON.stringify(definition, null, 1)}\n`;
  const renderers = traces.map(({ renderer }) => renderer);
  const full = {
    baselineVersion: BASELINE_VERSION,
    ...info,
    renderers: { traces: renderers, images: renderers.includes('java') ? 'java' : 'browser' },
    definition: sha256Of(definitionText),
  };
  await writeFile(join(directory, 'baseline.json'), `${JSON.stringify(full, null, 2)}\n`);
  await writeFile(join(directory, 'definition.json'), definitionText);
  for (const trace of traces) {
    await writeFile(join(directory, `${trace.renderer}.trace.json`), traceText(trace));
  }
}

/**
 * 記録を、描いたもの1件を1行にして書く。レビューの差分で、変わった部品だけが見えるようにする。
 *
 * @param {RenderTrace} trace 描画の記録
 * @returns {string} JSON
 */
function traceText({ entries, ...rest }) {
  const head = JSON.stringify(rest).slice(0, -1);
  return `${head},"entries":[\n${entries.map((entry) => JSON.stringify(entry)).join(',\n')}\n]}\n`;
}

/**
 * 描画結果を読む。
 *
 * @param {string} directory 描画結果のフォルダ
 * @returns {Promise<Baseline | undefined>} 描画結果。フォルダがなければ undefined
 * @throws {Error} 読めないファイルがあるか、手で書き換えられているとき
 * @example await readBaseline('samples/baselines/itemLabel-v2-batch')
 */
export async function readBaseline(directory) {
  if (!(await exists(join(directory, 'baseline.json')))) return undefined;
  /** @type {BaselineInfo} */
  const info = JSON.parse(await readFile(join(directory, 'baseline.json'), 'utf8'));
  if (info.baselineVersion !== BASELINE_VERSION) {
    throw new Error(`基準の形の版が違います：${directory}（${info.baselineVersion}）`);
  }
  const definitionText = await readFile(join(directory, 'definition.json'), 'utf8');
  if (sha256Of(definitionText) !== info.definition) {
    throw new Error(`基準の definition.json が、承認したものと違います：${directory}`);
  }
  const traces = await Promise.all(
    info.renderers.traces.map(async (renderer) =>
      renderTraceSchema.parse(
        JSON.parse(await readFile(join(directory, `${renderer}.trace.json`), 'utf8')),
      ),
    ),
  );
  return { info, definition: JSON.parse(definitionText), traces, directory };
}

/**
 * @param {Baseline} baseline 描画結果
 * @param {number} page 何ページ目か（1 から）
 * @returns {Promise<import('./color-image.mjs').ColorImage>} ページの画像
 * @example await readPageImage(baseline, 1)
 */
export async function readPageImage({ directory }, page) {
  return decodePng(await readFile(join(directory, pageImageName(page))));
}

/**
 * @param {number} page 何ページ目か（1 から）
 * @returns {string} ページ画像のファイル名
 * @example pageImageName(1) // 'page-1.png'
 */
export function pageImageName(page) {
  return `page-${page}.png`;
}

/**
 * 描く元か比べ方の違い。
 *
 * @param {BaselineConditions} before 承認済み
 * @param {BaselineConditions} after 今
 * @returns {string[]} 違いの説明。なければ空
 * @example conditionProblems(baseline.info.conditions, current.info.conditions) // ['印字データが違います']
 */
export function conditionProblems(before, after) {
  const names = [...new Set([...Object.keys(before.images), ...Object.keys(after.images)])];
  return [
    ...(before.data === after.data ? [] : ['印字データが、承認したときと違います']),
    ...names
      .filter((name) => before.images[name] !== after.images[name])
      .map((name) => `画像が、承認したときと違います：${name}`),
    ...(before.fonts === after.fonts
      ? []
      : ['書体が、承認したときと違います（download-fonts.sh で取得し直してください）']),
    ...(before.dpi === after.dpi ? [] : [`解像度が違います：${before.dpi}・${after.dpi}`]),
  ];
}

/**
 * ページ画像の不足・破損と、記録とのページ数の違い。
 *
 * @param {Baseline} baseline 描画結果
 * @returns {Promise<string[]>} 問題の説明。なければ空
 * @example await imageProblems(candidate) // ['ページの画像を読めません：page-2.png（…）']
 */
export async function imageProblems(baseline) {
  const { pages } = baseline.info;
  /** @type {string[]} */
  const problems = [];
  for (const { renderer, pageCount } of baseline.traces) {
    if (pageCount === null || pageCount === pages) continue;
    problems.push(`ページ数が、描画の記録（${renderer}）と違います：${pages}・${pageCount}`);
  }
  for (let page = 1; page <= pages; page += 1) {
    try {
      await readPageImage(baseline, page);
    } catch (error) {
      const reason = error instanceof Error ? error.message : String(error);
      problems.push(`ページの画像を読めません：${pageImageName(page)}（${reason}）`);
    }
  }
  return problems;
}

/**
 * 候補を、承認済みの基準の置き場に写す。すべて写し終えてから前の基準と入れ替え、途中で失敗しても前の基準を残す。
 *
 * @param {string} candidate 候補のフォルダ
 * @param {string} approved 承認済みの基準のフォルダ
 * @throws {Error} 2つのフォルダが重なっているとき・写せないとき
 */
export async function approveCandidate(candidate, approved) {
  if (await foldersOverlap(candidate, approved)) {
    throw new Error(`候補と承認済みの基準のフォルダが重なっています：${candidate}・${approved}`);
  }
  // 名前を変えるだけで入れ替えられるよう、同じ場所に作る。
  const [fresh, old] = [`${approved}.new`, `${approved}.old`];
  await rm(fresh, { recursive: true, force: true });
  try {
    await copyResult(candidate, fresh);
    await replaceFolder(fresh, approved, old);
  } finally {
    await rm(fresh, { recursive: true, force: true });
  }
}

/**
 * @param {string} fresh 新しいフォルダ
 * @param {string} target 置き換えるフォルダ。なくてもよい
 * @param {string} old 前のフォルダを、置き換えが終わるまで残しておく場所
 */
async function replaceFolder(fresh, target, old) {
  const hasOld = await exists(target);
  if (hasOld) {
    await rm(old, { recursive: true, force: true });
    await rename(target, old);
  }
  try {
    await rename(fresh, target);
  } catch (error) {
    if (hasOld) await rename(old, target);
    throw error;
  }
  if (hasOld) await rm(old, { recursive: true, force: true });
}

/**
 * @param {string} candidate 候補のフォルダ
 * @param {string} directory 写す先
 */
async function copyResult(candidate, directory) {
  await mkdir(directory, { recursive: true });
  // 比べたときに作った画像（*-diff.png）などは写さない。
  const names = (await readdir(candidate)).filter((name) =>
    /^(?:baseline|definition|browser\.trace|java\.trace)\.json$|^page-\d+\.png$/.test(name),
  );
  for (const name of names) await cp(join(candidate, name), join(directory, name));
}

/**
 * @param {string} path ファイルかフォルダ
 * @returns {Promise<boolean>} あるか
 */
function exists(path) {
  return access(path).then(
    () => true,
    () => false,
  );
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
