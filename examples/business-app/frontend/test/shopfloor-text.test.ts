import { describe, expect, it } from 'vitest';
import type { OrderSummary } from '../src/api/types.js';
import { operationForRouting } from '../src/shopfloor/route.js';
import { orderHeadlineOf, updatedAtText } from '../src/shopfloor/order-text.js';
import {
  documentPdfPath,
  OPEN_TRAVELERS_PDF_PATH,
  workPackPdfPath,
} from '../src/shopfloor/pdf-paths.js';

/** 製造現場の画面に出す文と、サーバの PDF の場所。 */
const ORDER: OrderSummary = {
  orderNo: 'MO-2612-0418',
  itemCode: 'BR-2040',
  itemName: 'ブラケット',
  quantity: 120,
  unit: '個',
  lotNo: 'L2612-07',
  dueDate: '2026-12-10',
  priority: '特急',
  status: 'RUNNING',
  completed: 3,
  total: 7,
  current: { seq: 40, name: '曲げ' },
  routing: [],
};

describe('サーバの PDF の場所', () => {
  it('工程管理票と作業指示書は、製造指図番号と工程で決まる', () => {
    expect(documentPdfPath('MO-2612-0418', 'traveler', 'current')).toBe(
      'orders/MO-2612-0418/traveler.pdf',
    );
    expect(documentPdfPath('MO-2612-0418', 'instruction', 40)).toBe(
      'orders/MO-2612-0418/instruction.pdf?op=40',
    );
    expect(documentPdfPath('MO-2612-0418', 'instruction', 'all')).toBe(
      'orders/MO-2612-0418/instruction.pdf?op=all',
    );
  });

  it('製造指図番号の / や ? は、別の場所を指さないようにエスケープする', () => {
    expect(documentPdfPath('A/B?x', 'traveler', 'current')).toBe('orders/A%2FB%3Fx/traveler.pdf');
    expect(workPackPdfPath('A/B')).toBe('orders/A%2FB/work-pack.pdf');
  });

  it('日次の一括出力は、製造指図によらない', () => {
    expect(OPEN_TRAVELERS_PDF_PATH).toBe('open-travelers.pdf');
  });
});

describe('画面に出す文', () => {
  it('更新時刻は、操作画面では年から、モニタでは月から出す', () => {
    expect(updatedAtText('2026-12-04T10:15:30', { withYear: true })).toBe('2026/12/04 10:15:30');
    expect(updatedAtText('2026-12-04T10:15:30', { withYear: false })).toBe('12/04 10:15:30');
    expect(updatedAtText(undefined, { withYear: true })).toBe('');
  });

  it('モニタの見出しは、品目・ロット・進み具合・作業中の工程を出す', () => {
    expect(orderHeadlineOf(ORDER)).toEqual({
      item: 'BR-2040　ブラケット',
      lot: 'L2612-07・120 個',
      progress: '3／7 工程',
      current: '40 曲げ',
      isUrgent: true,
    });
  });

  it('すべての工程が終わった製造指図は「全工程 完了」と出し、特急でなければ目立たせない', () => {
    const done = orderHeadlineOf({ ...ORDER, current: null, priority: '通常' });
    expect(done.current).toBe('全工程 完了');
    expect(done.isUrgent).toBe(false);
  });
});

describe('製造指図を選び直したときの工程', () => {
  const routing = [
    { seq: 10, name: '切断' },
    { seq: 15, name: '曲げ' },
  ];

  it('選んだ指図にない工程番号は、作業中の工程に戻す', () => {
    expect(operationForRouting(30, routing)).toBe('current');
  });

  it('選んだ指図にもある工程番号と、番号でない選び方はそのまま使う', () => {
    expect(operationForRouting(15, routing)).toBe(15);
    expect(operationForRouting('all', routing)).toBe('all');
    expect(operationForRouting('current', [])).toBe('current');
  });
});
