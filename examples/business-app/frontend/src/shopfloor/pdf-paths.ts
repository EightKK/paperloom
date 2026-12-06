import type { DocumentKind, OperationChoice } from './route.js';

/**
 * 製造現場のサーバが作る PDF の場所（/api/mes/ からの相対パス。use-shopfloor.ts の shopfloorPdfUrl に渡す）。
 * 製造指図番号は URL のパスに入れるので、/ や ? を含む番号でも別の場所を指さないようにエスケープする。
 */

/** 工程管理票か作業指示書（op の工程）の PDF。 */
export function documentPdfPath(orderNo: string, doc: DocumentKind, op: OperationChoice): string {
  const order = `orders/${encodeURIComponent(orderNo)}`;
  return doc === 'traveler'
    ? `${order}/traveler.pdf`
    : `${order}/instruction.pdf?${new URLSearchParams({ op: String(op) }).toString()}`;
}

/** 工程管理票と全工程の作業指示書を1つにした PDF（作業パック）。 */
export function workPackPdfPath(orderNo: string): string {
  return `orders/${encodeURIComponent(orderNo)}/work-pack.pdf`;
}

/** 未完了の製造指図の工程管理票をまとめた PDF（日次の一括出力）。 */
export const OPEN_TRAVELERS_PDF_PATH = 'open-travelers.pdf';
