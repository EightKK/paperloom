import type { RenderTrace, TraceEntry } from '@paperloom/core';

export type FormTestFailureCode =
  /** 記録が、別の帳票か別の版のもの。 */
  | 'form_mismatch'
  /** ページ数が違う。 */
  | 'page_count'
  /** 対象の部品が帳票定義にない。 */
  | 'unknown_target'
  /** 部品はあるが、指定したページ・件・行などのものがない。 */
  | 'not_found'
  /** 対象が1つに決まらない。 */
  | 'ambiguous'
  | 'count'
  | 'visible'
  | 'value'
  | 'text'
  | 'source_field'
  | 'bounds'
  | 'min_font'
  /** 記録に、確かめるのに要る項目がない。一致とも不一致とも言えないので、失敗として扱う。 */
  | 'undetermined';

/** 期待値と違っていたこと1つ。 */
export interface FormTestFailure {
  readonly code: FormTestFailureCode;
  readonly testName: string;
  readonly form: string;
  readonly version: number;
  readonly dataset: string;
  readonly renderer: RenderTrace['renderer'];
  /** 期待値ファイルの assertions の何番目か（0 から）。帳票全体の検査では undefined。 */
  readonly assertionIndex?: number;
  readonly description?: string;
  /** 対象の部品の id と場所。 */
  readonly id?: string;
  readonly path?: string;
  /** 実際に描いたところ。 */
  readonly position?: Pick<
    TraceEntry,
    'page' | 'recordIndex' | 'copyId' | 'slotIndex' | 'rowIndex'
  >;
  /** 期待値と実測値。印字データの値を含むものは、値を出す指定をしたときだけ持つ。 */
  readonly expected?: unknown;
  readonly actual?: unknown;
  /** 値を出さない指定のために、期待値と実測値を除いたか。 */
  readonly isRedacted?: true;
}

const LABELS: Readonly<Record<FormTestFailureCode, string>> = {
  form_mismatch: '帳票か版が違う記録です',
  page_count: 'ページ数が違います',
  unknown_target: '帳票定義にない部品です',
  not_found: '指定したページ・件・行に対象がありません',
  ambiguous: '対象が1つに決まりません（ページ・件・行か count を指定してください）',
  count: '数が違います',
  visible: '表示・非表示が違います',
  value: '値が違います',
  text: '表示した文字が違います',
  source_field: '値の参照元が違います',
  bounds: '位置か大きさが違います',
  min_font: '文字が小さすぎます',
  undetermined: '測れなかったので判定できません',
};

/**
 * 失敗を1行の説明にする。
 *
 * @example formatFormTestFailure(failure)
 * // '売上明細表（salesLedger v1・standard・java） /body/children/10（2ページ・1件目）：値が違います（期待 1725000・実際 4145200）'
 */
export function formatFormTestFailure(failure: FormTestFailure): string {
  const { testName, form, version, dataset, renderer } = failure;
  const target = [failure.id, failure.path].filter(Boolean).join(' ');
  const position = failure.position === undefined ? '' : `（${positionText(failure.position)}）`;
  const description = failure.description === undefined ? '' : `［${failure.description}］`;
  return (
    `${testName}（${form} v${version}・${dataset}・${renderer}） ${target}${position}${description}：` +
    `${LABELS[failure.code]}${comparisonText(failure)}`
  );
}

function comparisonText({ expected, actual, isRedacted }: FormTestFailure): string {
  if (isRedacted) return '（値は出していません）';
  if (expected === undefined && actual === undefined) return '';
  return `（期待 ${JSON.stringify(expected)}・実際 ${JSON.stringify(actual)}）`;
}

function positionText(position: NonNullable<FormTestFailure['position']>): string {
  const { page, recordIndex, copyId, slotIndex, rowIndex } = position;
  return [
    ...(page === null ? [] : [`${page}ページ`]),
    `${recordIndex + 1}件目`,
    ...(copyId === undefined ? [] : [`部 ${copyId}`]),
    ...(slotIndex === undefined ? [] : [`面 ${slotIndex + 1}`]),
    ...(rowIndex === undefined ? [] : [`${rowIndex + 1}行目`]),
  ].join('・');
}
