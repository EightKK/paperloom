// 自動で作った試験データを描いた記録から、ページの過不足・行の欠落と重複・文字のはみ出しを見つける。
import { parseFieldReference } from '@paperloom/core';

/** @typedef {import('@paperloom/core').FormDefinition} FormDefinition */
/** @typedef {import('@paperloom/core').RenderTrace} RenderTrace */
/** @typedef {import('@paperloom/core').TraceEntry} TraceEntry */
/** @typedef {import('@paperloom/core').ValidSampleCase} ValidSampleCase */

/**
 * はみ出しとして扱う長さ（mm）。ブラウザの診断が許す計測の丸め（1px）と同じにして、画面の診断と判定をそろえる。
 */
const OVERFLOW_TOLERANCE_MM = 25.4 / 96;

/**
 * @typedef {object} SampleFinding 描いた結果の問題
 * @property {boolean} isFailure 不合格にするか。false は、文字数や数値の上限が決まっていない項目のはみ出し
 * @property {string} message 説明
 */

/**
 * 1つの記録を確かめる。
 *
 * @param {FormDefinition} definition 帳票定義
 * @param {ValidSampleCase} sample 描いた試験データ
 * @param {RenderTrace} trace 描画の記録
 * @returns {SampleFinding[]} 問題。同じ部品の同じ問題は1つにまとめる
 * @example judgeTrace(definition, sample, trace).filter(({ isFailure }) => isFailure)
 */
export function judgeTrace(definition, sample, trace) {
  const findings = [
    ...pageFindings(sample, trace),
    ...rowFindings(definition, sample, trace),
    ...splitFindings(definition, trace),
    ...relaxedFindings(trace),
    ...overflowFindings(definition, trace),
  ];
  return [...new Map(findings.map((finding) => [finding.message, finding])).values()];
}

/**
 * @param {ValidSampleCase} sample
 * @param {RenderTrace} trace
 * @returns {SampleFinding[]}
 */
function pageFindings({ expectedPages }, { pageCount }) {
  if (expectedPages === undefined || pageCount === expectedPages) return [];
  const message = `ページ数が違います（想定 ${expectedPages}、実際 ${pageCount ?? '測定不能'}）`;
  return [{ isFailure: true, message }];
}

/**
 * 表が、一覧のすべての行を1回ずつ描いているか。ページによって表を描かない帳票は、行が出ないのが正しいことがあるので
 * 確かめない。
 *
 * @param {FormDefinition} definition
 * @param {ValidSampleCase} sample
 * @param {RenderTrace} trace
 * @returns {SampleFinding[]}
 */
function rowFindings(definition, { records }, { entries }) {
  /** @type {Map<string, { table: TraceEntry, isVisible: boolean, rows: number[] }>} */
  const tables = new Map();
  /** @param {string} path @param {TraceEntry} entry */
  const keyOf = (path, { recordIndex, copyId }) => JSON.stringify([path, recordIndex, copyId]);
  for (const entry of entries) {
    if (entry.type !== 'table' && entry.type !== 'fixedTable') continue;
    const known = tables.get(keyOf(entry.path, entry));
    const isVisible = entry.visible && known?.isVisible !== false;
    tables.set(keyOf(entry.path, entry), { table: entry, isVisible, rows: [] });
  }
  for (const entry of entries) {
    const path = /^(.*)\/columns\/0$/.exec(entry.path)?.[1];
    if (path === undefined || entry.type !== 'cell' || entry.rowIndex === undefined) continue;
    if (entry.continued !== true) tables.get(keyOf(path, entry))?.rows.push(entry.rowIndex);
  }
  return [...tables.values()].flatMap(({ table, isVisible, rows }) => {
    if (!isVisible) return [];
    const { source } = /** @type {{ source: string }} */ (valueAt(definition, table.path));
    const count = records[table.recordIndex]?.lists?.[source]?.length ?? 0;
    const drawn = [...rows].sort((left, right) => left - right);
    if (drawn.length === count && drawn.every((row, index) => row === index)) return [];
    const message = `${table.path} が、一覧 ${source} の行を1回ずつ描いていません（${count} 行に対して ${drawn.length} 行）`;
    return [{ isFailure: true, message }];
  });
}

/**
 * @param {FormDefinition} definition
 * @param {RenderTrace} trace
 * @returns {SampleFinding[]}
 */
function overflowFindings(definition, { entries }) {
  return entries.flatMap((entry) => {
    const { overflowMm } = entry;
    if (!entry.visible || overflowMm === undefined) return [];
    const place = describeEntry(entry);
    if (overflowMm === null) {
      return [{ isFailure: true, message: `${place}のはみ出しを測れません` }];
    }
    const excess = Math.max(overflowMm.width, overflowMm.height ?? 0);
    if (excess <= OVERFLOW_TOLERANCE_MM) return [];
    const isFailure = hasLimit(definition, entry);
    const note = isFailure ? '' : '（上限が決まっていない項目）';
    return [{ isFailure, message: `${place}が枠に収まりません${note}` }];
  });
}

/**
 * 1ページに収まらない部品（表を除く）。Java は、中の文字や表の行の途中でも、ページの境で切って続きを描く。
 * ブラウザは行の間で改ページするので、見た目が変わる。帳票の作り方の問題とは限らないので、合否には含めない。
 *
 * @param {FormDefinition} definition
 * @param {RenderTrace} trace
 * @returns {SampleFinding[]}
 */
function splitFindings(definition, { pageBreaks }) {
  return (pageBreaks ?? []).flatMap(({ reason, path }) => {
    if (reason !== 'tallContent' || path === undefined) return [];
    const { type } = /** @type {{ type?: string }} */ (valueAt(definition, path) ?? {});
    if (type === 'table') return [];
    const message = `${path} が1ページに収まらず、途中で切って次のページに続けています`;
    return [{ isFailure: false, message }];
  });
}

/**
 * 表の改ページで守れなかった、同じページに置く指定（group の keepTogether、rowBreaks の keepWithPrevious・keepWithNext）。
 * 1ページに入らない件数のデータでは避けられず、明細は欠けないので、合否には含めない。
 *
 * @param {RenderTrace} trace
 * @returns {SampleFinding[]}
 */
function relaxedFindings({ pageBreaks }) {
  return (pageBreaks ?? []).flatMap(({ page, path, rowIndex, relaxedRules }) => {
    if (relaxedRules === undefined) return [];
    const place = `${path} の ${(rowIndex ?? 0) + 1} 行目の前（${page} ページの先頭）`;
    const message = `${place}で改ページし、同じページに置く指定（${relaxedRules.join('・')}）を守れていません`;
    return [{ isFailure: false, message }];
  });
}

/** @param {TraceEntry} entry */
function describeEntry({ path, componentId, sourceField }) {
  const names = [...new Set([componentId, sourceField])].filter((name) => name !== undefined);
  return `${path}${names.length === 0 ? '' : `（${names.join('・')}）`}`;
}

/**
 * 描いた値の長さに上限があるか。上限を決めていない項目は、仮の長さで試しているだけなので、収まらなくても不合格に
 * しない。集計は行の数でいくらでも大きくなるので、上限がないものとして扱う。
 *
 * @param {FormDefinition} definition
 * @param {TraceEntry} entry
 * @returns {boolean}
 */
function hasLimit(definition, { path, sourceField, rowIndex }) {
  if (sourceField === undefined) return true;
  const { values, lists } = definition.inputs;
  if (rowIndex !== undefined) {
    const table = valueAt(definition, path.replace(/\/(?:columns|group)\/.*$/, ''));
    const { source } = /** @type {{ source: string }} */ (table);
    return isLimited(lists?.[source]?.fields[sourceField]);
  }
  const reference = parseFieldReference(sourceField);
  if (reference?.kind === 'value') return isLimited(values?.[reference.key]);
  const unlimited = ['listSum', 'listCount', 'pageSum', 'pageCarriedSum'];
  return reference === undefined || !unlimited.includes(reference.kind);
}

/** @param {import('@paperloom/core').FieldSpec | undefined} spec */
function isLimited(spec) {
  if (spec?.type === 'string') return spec.maxLength !== undefined;
  if (spec?.type === 'number') return spec.max !== undefined;
  return true;
}

/**
 * @param {unknown} root
 * @param {string} pointer JSON Pointer（帳票定義の部品の場所なので、~ と / の置き換えは出てこない）
 * @returns {unknown}
 */
function valueAt(root, pointer) {
  return pointer
    .split('/')
    .slice(1)
    .reduce((value, key) => /** @type {any} */ (value)?.[key], root);
}
