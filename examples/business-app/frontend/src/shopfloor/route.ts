import type { OperationRef } from '../api/types.js';
import type { FitMode } from '../components/fit-mode.js';

/**
 * 製造現場の画面の指定（URL の検索パラメータ。screen=shopfloor と一緒に使う）。
 * モニタは別タブで開くので、表示する内容をすべて URL で渡す。
 *
 * | パラメータ | 値 | 意味 |
 * |---|---|---|
 * | view | monitor | モニタ表示（省略すると操作画面） |
 * | order | MO-2612-0418 | 製造指図番号 |
 * | doc | traveler・instruction | 工程管理票・作業指示書 |
 * | op | current・all・工程番号 | 作業指示書の工程。current は作業中の工程に合わせて切り替える |
 * | fit | page・width | モニタで1ページ全体を見せるか、幅に合わせるか |
 * | interval | 秒 | モニタのページ送りの間隔。0 で送らない |
 */

export type DocumentKind = 'traveler' | 'instruction';
export type OperationChoice = 'current' | 'all' | number;

export interface Route {
  readonly view: 'console' | 'monitor';
  readonly orderNo: string | undefined;
  readonly doc: DocumentKind;
  readonly op: OperationChoice;
  readonly fit: FitMode;
  readonly interval: number;
}

const DEFAULT_INTERVAL_SEC = 12;

function operationChoiceOf(value: string | null): OperationChoice {
  if (value === 'all') return 'all';
  const seq = Number(value);
  return value !== null && Number.isInteger(seq) && seq > 0 ? seq : 'current';
}

/**
 * 製造指図を選んだときに使う工程。前の指図で選んだ工程番号が、選んだ指図の工程になければ、作業中の工程に戻す。
 * 番号を残すと、選択欄は空のまま、ない工程の作業指示書を求めてエラーになる。
 */
export function operationForRouting(
  op: OperationChoice,
  routing: readonly OperationRef[],
): OperationChoice {
  return typeof op !== 'number' || routing.some((entry) => entry.seq === op) ? op : 'current';
}

export function parseRoute(search: string): Route {
  const params = new URLSearchParams(search);
  const interval = Number(params.get('interval') ?? DEFAULT_INTERVAL_SEC);
  return {
    view: params.get('view') === 'monitor' ? 'monitor' : 'console',
    orderNo: params.get('order') ?? undefined,
    doc: params.get('doc') === 'instruction' ? 'instruction' : 'traveler',
    op: operationChoiceOf(params.get('op')),
    fit: params.get('fit') === 'width' ? 'width' : 'page',
    interval: Number.isFinite(interval) && interval >= 0 ? interval : DEFAULT_INTERVAL_SEC,
  };
}

export function routeToSearch(route: Route): string {
  const params = new URLSearchParams({ screen: 'shopfloor' });
  if (route.view === 'monitor') params.set('view', 'monitor');
  if (route.orderNo !== undefined) params.set('order', route.orderNo);
  params.set('doc', route.doc);
  if (route.doc === 'instruction') params.set('op', String(route.op));
  if (route.view === 'monitor') {
    params.set('fit', route.fit);
    params.set('interval', String(route.interval));
  }
  return `?${params.toString()}`;
}
