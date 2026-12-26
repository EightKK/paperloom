// ブラウザと Java の描画の記録（schema/render-trace.schema.json）を突き合わせる。画素の割合では見落とす、
// 1文字の違い・小さな位置のずれ・片方だけが描いていない部品を見つける。
import { renderTraceSchema } from '@paperloom/core';

/** @typedef {import('@paperloom/core').RenderTrace} RenderTrace */
/** @typedef {import('@paperloom/core').TraceEntry} TraceEntry */

/**
 * @typedef {object} Tolerance 許す差
 * @property {number} positionMm 枠の4つの辺の位置（mm）
 * @property {number} fontPt 文字の大きさ（pt）
 * @property {number} overflowMm はみ出した長さ（mm）
 */

/**
 * 部品の種類ごとの許す差。作例の全部の帳票の実測（2026-12-26）から決めた。
 *
 * - 位置：ブラウザの画面と Java では、用紙の余白を px に丸めるところが違う。実測の最大は box が 0.242mm、
 *   ほかの部品は 0.201mm、バーコードは 0.132mm。読み取りに響くバーコードは小さくする
 * - 文字の大きさ：縮める文字は 0.25pt の刻みで大きさを選ぶ。字幅の計り方の小さな違いで、1段ずれることがある
 * - はみ出し：長い1行の字幅の計り方の違いが積もる。実測の最大は 0.507mm
 *
 * @type {Readonly<{ default: Tolerance, byType: Readonly<Partial<Record<TraceEntry['type'], Partial<Tolerance>>>> }>}
 */
export const TRACE_TOLERANCE = Object.freeze({
  default: Object.freeze({ positionMm: 0.25, fontPt: 0.25, overflowMm: 0.6 }),
  byType: Object.freeze({ barcode: Object.freeze({ positionMm: 0.15 }) }),
});

/** 違いを1つの組で並べる数の上限。1つの原因で全部の行が違うことが多く、全部並べると読めない。 */
export const MAX_REPORTED = 20;

/**
 * 2つの記録を突き合わせる。
 *
 * @param {unknown} browser ブラウザの記録
 * @param {unknown} java Java の記録
 * @returns {string[]} 違いの説明。一致していれば空。測れなかった項目は「判定不能」として違いに含める
 * @example compareTraces(browser, java) // ['/body/children/2（1ページ・1件目）：文字が違います']
 */
export function compareTraces(browser, java) {
  const [left, right] = [parsed(browser, 'ブラウザ'), parsed(java, 'Java')];
  const problems = [...left.problems, ...right.problems];
  if (left.trace === undefined || right.trace === undefined) return problems;
  const isPaged = left.trace.pageCount !== null;
  return [
    ...compareSummary(left.trace, right.trace),
    ...compareEntries(left.trace, right.trace, isPaged),
  ];
}

/**
 * @param {unknown} input 記録
 * @param {string} name 描いたものの名前
 * @returns {{ trace?: RenderTrace, problems: string[] }} 形が正しければ記録、正しくなければ説明
 */
function parsed(input, name) {
  const result = renderTraceSchema.safeParse(input);
  if (result.success) return { trace: result.data, problems: [] };
  return {
    problems: result.error.issues.map(
      (issue) => `${name}の記録の形が違います：/${issue.path.join('/')} ${issue.message}`,
    ),
  };
}

/**
 * 帳票の id・版と、改ページ。flow の帳票では、ブラウザが改ページを測れない（null）ので比べない。
 *
 * @param {RenderTrace} browser
 * @param {RenderTrace} java
 * @returns {string[]}
 */
function compareSummary(browser, java) {
  /** @type {(keyof RenderTrace)[]} */
  const always = ['formId', 'formVersion', 'includesValues'];
  /** @type {(keyof RenderTrace)[]} */
  const measured = ['pageCount', 'pageBreaks'];
  const names = [...always, ...measured.filter((name) => browser[name] !== null)];
  return names
    .filter((name) => !isSame(browser[name], java[name]))
    .map((name) => difference(name, browser[name], java[name]));
}

/**
 * @param {RenderTrace} browser
 * @param {RenderTrace} java
 * @param {boolean} isPaged ページと位置を比べられる帳票か
 * @returns {string[]}
 */
function compareEntries(browser, java, isPaged) {
  const left = byKey(browser.entries, isPaged);
  // flow の帳票では、Java だけが部品をページごとに分けて記録するので、続きを除いて数をそろえる。
  const right = byKey(isPaged ? java.entries : java.entries.filter((e) => !e.continued), isPaged);
  const keys = new Set([...left.keys(), ...right.keys()]);
  return [...keys].flatMap((key) => {
    const [ours, theirs] = [left.get(key) ?? [], right.get(key) ?? []];
    if (ours.length !== theirs.length) {
      return [`${key}：記録の数が違います（ブラウザ ${ours.length}・Java ${theirs.length}）`];
    }
    return ours.flatMap((entry, index) =>
      compareEntry(entry, /** @type {TraceEntry} */ (theirs[index]), isPaged).map(
        (problem) => `${key}：${problem}`,
      ),
    );
  });
}

/**
 * @param {readonly TraceEntry[]} entries
 * @param {boolean} isPaged
 * @returns {Map<string, TraceEntry[]>} 場所とページなどが同じもの
 */
function byKey(entries, isPaged) {
  /** @type {Map<string, TraceEntry[]>} */
  const groups = new Map();
  for (const entry of entries) {
    const key = keyOf(entry, isPaged);
    groups.set(key, [...(groups.get(key) ?? []), entry]);
  }
  return groups;
}

/**
 * @param {TraceEntry} entry
 * @param {boolean} isPaged
 * @returns {string} どこの何かを表す文字
 */
function keyOf(entry, isPaged) {
  const parts = [
    ...(isPaged ? [`${entry.page}ページ`] : []),
    `${entry.recordIndex + 1}件目`,
    ...(entry.copyId === undefined ? [] : [`部 ${entry.copyId}`]),
    ...(entry.slotIndex === undefined ? [] : [`面 ${entry.slotIndex + 1}`]),
    ...(entry.rowIndex === undefined ? [] : [`${entry.rowIndex + 1}行目`]),
  ];
  const id = entry.componentId === undefined ? '' : ` ${entry.componentId}`;
  return `${entry.path}${id}（${parts.join('・')}）`;
}

/**
 * @param {TraceEntry} browser
 * @param {TraceEntry} java
 * @param {boolean} isPaged
 * @returns {string[]}
 */
function compareEntry(browser, java, isPaged) {
  /** @type {(keyof TraceEntry)[]} */
  const exact = ['type', 'visible', 'hiddenReason', 'sourceField', 'value'];
  const problems = exact
    .filter((name) => !isSame(browser[name], java[name]))
    .map((name) => difference(name, browser[name], java[name]));
  const tolerance = { ...TRACE_TOLERANCE.default, ...TRACE_TOLERANCE.byType[browser.type] };
  // ページ番号は印刷のときに Chrome が描くので、ブラウザでは文字も大きさも測れない。
  const isUnmeasurable = browser.type === 'pageNumber' && !isPaged;
  return [
    ...problems,
    ...(isUnmeasurable
      ? []
      : [
          ...compareText(browser.displayText, java.displayText),
          ...compareNumbers('fontPt', browser.fontPt, java.fontPt, tolerance.fontPt),
          ...compareNumbers(
            'overflowMm',
            browser.overflowMm,
            java.overflowMm,
            tolerance.overflowMm,
          ),
        ]),
    ...(isPaged && !(isBlankText(browser) && isBlankText(java))
      ? compareNumbers(
          'boundsMm',
          edgesOf(browser.boundsMm),
          edgesOf(java.boundsMm),
          tolerance.positionMm,
        )
      : []),
  ];
}

/**
 * 文字のない、幅のない text か。空の文字の行の高さを、ブラウザは 0、Java は1行分とみなす。何も描かず、
 * 隣の部品の位置も変わらないので、この枠の位置は比べない。
 *
 * @param {TraceEntry} entry
 * @returns {boolean}
 */
function isBlankText({ type, displayText, boundsMm }) {
  return type === 'text' && displayText === '' && boundsMm?.width === 0;
}

/**
 * @param {string | null | undefined} browser
 * @param {string | null | undefined} java
 * @returns {string[]}
 */
function compareText(browser, java) {
  if (browser === null || java === null) return [undetermined('displayText')];
  return browser === java ? [] : [difference('displayText', browser, java)];
}

/**
 * 数か、数を持つ項目を、許す差で比べる。
 *
 * @param {string} name 項目の名前
 * @param {number | Record<string, number | undefined> | null | undefined} browser
 * @param {number | Record<string, number | undefined> | null | undefined} java
 * @param {number} tolerance 許す差
 * @returns {string[]}
 */
function compareNumbers(name, browser, java, tolerance) {
  if (browser === null || java === null) return [undetermined(name)];
  if (browser === undefined || java === undefined) {
    return browser === java ? [] : [difference(name, browser, java)];
  }
  const [left, right] = [valuesOf(browser), valuesOf(java)];
  const names = new Set([...Object.keys(left), ...Object.keys(right)]);
  const isClose = [...names].every(
    (key) => Math.abs((left[key] ?? Number.NaN) - (right[key] ?? Number.NaN)) <= tolerance,
  );
  return isClose ? [] : [`${difference(name, browser, java)}（許す差 ${tolerance}）`];
}

/**
 * @param {number | Record<string, number | undefined>} value
 * @returns {Record<string, number | undefined>}
 */
function valuesOf(value) {
  return typeof value === 'number' ? { value } : value;
}

/**
 * 枠を4つの辺の位置にする。左上と大きさで比べると、右端のずれが2つの差の和になって見落とす。
 *
 * @param {TraceEntry['boundsMm']} bounds
 * @returns {Record<string, number> | null | undefined}
 */
function edgesOf(bounds) {
  if (bounds === null || bounds === undefined) return bounds;
  const { x, y, width, height } = bounds;
  return { left: x, top: y, right: x + width, bottom: y + height };
}

/**
 * @param {string} name
 * @param {unknown} browser
 * @param {unknown} java
 * @returns {string}
 */
function difference(name, browser, java) {
  return `${name} が違います（ブラウザ ${JSON.stringify(browser)}・Java ${JSON.stringify(java)}）`;
}

/**
 * @param {string} name
 * @returns {string}
 */
function undetermined(name) {
  return `${name} を測れなかったので、判定できません`;
}

/**
 * @param {unknown} left
 * @param {unknown} right
 * @returns {boolean} JSON にしたときに同じか
 */
function isSame(left, right) {
  return JSON.stringify(left) === JSON.stringify(right);
}
