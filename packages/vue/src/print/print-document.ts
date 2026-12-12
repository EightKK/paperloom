import { nextTick } from 'vue';
import { claimPageStyle } from './page-style-element.js';
import { waitUntilReady } from './readiness.js';

const printing = new WeakSet<Document>();

/** Vue の更新を待ち、指定した帳票（省略時は先頭）だけの用紙設定で印刷画面を開く。
 *
 * @param root 印刷する PaperloomDocument の要素。Shadow DOM 内では明示的に渡す。
 * @returns 印刷画面が閉じたときに完了する。印刷とキャンセルは区別できない。
 * @example await printDocument(documentRoot)
 */
export async function printDocument(root?: HTMLElement): Promise<void> {
  const doc = root?.ownerDocument ?? document;
  if (printing.has(doc)) throw new Error('すでに印刷中です');
  printing.add(doc);
  try {
    // 同じイベントで変更した props が反映されるまで、古い ready を読まない。
    await nextTick();
    const element = root ?? doc.querySelector<HTMLElement>('.pl-document');
    const view = doc.defaultView;
    if (
      !element ||
      !view ||
      !element.matches('.pl-document') ||
      !element.isConnected ||
      element.ownerDocument !== doc
    ) {
      throw new Error('印刷する帳票が見つかりません');
    }
    const generation = element.dataset.plGeneration;
    const checkTarget = () => {
      if (
        !element.isConnected ||
        element.ownerDocument !== doc ||
        element.dataset.plGeneration !== generation
      ) {
        throw new Error('印刷対象が変更されました');
      }
    };
    await waitUntilReady(element, undefined, checkTarget);
    checkTarget();
    await printTarget(element, view);
  } finally {
    printing.delete(doc);
  }
}

/** 対象の帳票と用紙設定を印刷画面が閉じるまで保持する。 */
async function printTarget(element: HTMLElement, view: Window): Promise<void> {
  const doc = element.ownerDocument;
  const css = element.dataset.plPageCss;
  if (!css) throw new Error('印刷する帳票の用紙設定が見つかりません');
  const style = claimPageStyle(doc, true);
  try {
    element.setAttribute('data-pl-print-target', '');
    style.update(
      css +
        '\n@media print { :root { --pl-other-document-display: none; } .pl-document:not([data-pl-print-target]) { display: none !important; } }',
    );
    await openPrintDialog(view);
  } finally {
    element.removeAttribute('data-pl-print-target');
    style.release();
  }
}

// afterprint が届かない環境でも、以降の印刷を永久に止めない。
const PRINT_TIMEOUT_MS = 5 * 60 * 1000;

async function openPrintDialog(view: Window): Promise<void> {
  let finish!: () => void;
  let timer: number | undefined;
  const closed = new Promise<void>((resolve, reject) => {
    finish = resolve;
    timer = view.setTimeout(
      () => reject(new Error('印刷画面の終了を確認できませんでした')),
      PRINT_TIMEOUT_MS,
    );
  });
  // 同期印刷では print が戻る前に afterprint が発生する。
  view.addEventListener('afterprint', finish);
  view.addEventListener('pagehide', finish);
  try {
    view.print();
    await closed;
  } finally {
    view.clearTimeout(timer);
    view.removeEventListener('afterprint', finish);
    view.removeEventListener('pagehide', finish);
  }
}
