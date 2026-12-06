import type { OrderSummary } from '../api/types.js';

/**
 * 製造現場の画面に出す文。画面のコンポーネントは表示だけにし、文の組み立てはここでテストする。
 */

/** モニタの上の帯に出す、製造指図の見出し。 */
export interface OrderHeadline {
  readonly item: string;
  readonly lot: string;
  readonly progress: string;
  readonly current: string;
  readonly isUrgent: boolean;
}

/** 優先度のうち、モニタで目立たせるもの。 */
const URGENT_PRIORITY = '特急';

/**
 * 実績の更新時刻（サーバの ISO 8601 の文字列）を、画面に出す形にする。
 * 操作画面は年から（2026/12/04 10:15:30）、場所の狭いモニタは月から（12/04 10:15:30）出す。
 *
 * @example updatedAtText('2026-12-04T10:15:30', { withYear: false }) // '12/04 10:15:30'
 */
export function updatedAtText(
  iso: string | undefined,
  options: { readonly withYear: boolean },
): string {
  const text = iso ?? '';
  return options.withYear
    ? text.replace(/^(\d{4})-(\d{2})-(\d{2})T/, '$1/$2/$3 ')
    : text.replace(/^\d{4}-(\d{2})-(\d{2})T/, '$1/$2 ');
}

/**
 * モニタの上の帯に出す、製造指図の見出し。
 *
 * @example orderHeadlineOf(order).progress // '3／7 工程'
 */
export function orderHeadlineOf(order: OrderSummary): OrderHeadline {
  return {
    item: `${order.itemCode}　${order.itemName}`,
    lot: `${order.lotNo}・${order.quantity} ${order.unit}`,
    progress: `${order.completed}／${order.total} 工程`,
    current: order.current === null ? '全工程 完了' : `${order.current.seq} ${order.current.name}`,
    isUrgent: order.priority === URGENT_PRIORITY,
  };
}
