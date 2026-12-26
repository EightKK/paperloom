import type { TraceBounds } from '@paperloom/core';
import type { ChangeAttribute } from './change-plan.js';

/** 変更前と変更後の違い1つ。同じ部品の同じ属性の違いは、行やページが違っても1つにまとめる。 */
export interface ChangeFinding {
  readonly operation: 'add' | 'remove' | 'change';
  /** どこで見つけたか。definition は帳票定義、browser・java は描画の記録。 */
  readonly source: 'definition' | 'browser' | 'java';
  /** 部品の id と場所。add は変更後、ほかは変更前の場所。 */
  readonly id?: string | undefined;
  readonly path: string;
  /** 部品の属性。page はページと改ページ、definition は部品ではない項目（/inputs など）。 */
  readonly attribute?: ChangeAttribute | 'page' | 'definition' | undefined;
  readonly before?: unknown;
  readonly after?: unknown;
  /** 最初に見つけたページ（ページが分かるときだけ）。 */
  readonly page?: number | undefined;
  /** まとめた数。 */
  readonly count: number;
  readonly isAllowed: boolean;
  readonly isProtected: boolean;
}

/** 用紙の上の範囲。 */
export interface PageRegion {
  readonly page: number;
  readonly boundsMm: TraceBounds;
}

const OPERATIONS = { add: '追加', remove: '削除', change: '変更' } as const;
const ATTRIBUTES: Readonly<Record<NonNullable<ChangeFinding['attribute']>, string>> = {
  text: '文字・値',
  source: '参照元',
  position: '位置',
  size: '大きさ',
  font: '書体・文字の大きさ',
  visibility: '表示の条件',
  style: '見た目の指定',
  overflow: 'はみ出し',
  page: 'ページ',
  definition: '定義の項目',
};
const SOURCES = { definition: '定義', browser: 'ブラウザ', java: 'Java' } as const;
/** 値を説明に出す長さの上限。inputs のような大きな項目で、行が読めなくなるのを防ぐ。 */
const MAX_VALUE_LENGTH = 80;

/**
 * 違いを1行の説明にする。
 *
 * @example formatChangeFinding(finding)
 * // '変更 数量 /body/children/14：位置（Java・1ページ・1 件、{"x":17.8,…} → {"x":18.8,…}）'
 */
export function formatChangeFinding(finding: ChangeFinding): string {
  const { operation, source, id, path, attribute, page, count, isProtected } = finding;
  const target = [id, path].filter(Boolean).join(' ');
  const where = [SOURCES[source], ...(page === undefined ? [] : [`${page}ページ`]), `${count} 件`];
  const values =
    operation === 'change' ? `、${valueText(finding.before)} → ${valueText(finding.after)}` : '';
  const name = attribute === undefined ? '' : `：${ATTRIBUTES[attribute]}`;
  return `${isProtected ? '［保護］' : ''}${OPERATIONS[operation]} ${target}${name}（${where.join('・')}${values}）`;
}

function valueText(value: unknown): string {
  const text = value === undefined ? 'なし' : JSON.stringify(value);
  return text.length > MAX_VALUE_LENGTH ? `${text.slice(0, MAX_VALUE_LENGTH)}…` : text;
}
