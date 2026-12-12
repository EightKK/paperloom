import { nextTick } from 'vue';
import { claimPageStyle } from './page-style-element.js';
import { waitUntilReady } from './readiness.js';

const printing = new WeakSet<Document>();

/** Vue の更新を待ち、指定した帳票（省略時は先頭）だけの用紙設定で印刷画面を開く。 */
export async function printDocument(root?: HTMLElement): Promise<void> {
  const doc = root?.ownerDocument ?? document;
  if (printing.has(doc)) throw new Error('すでに印刷中です');
  printing.add(doc);
  try {
    // 同じイベントで変更した props が反映されるまで、古い ready を読まない。
    await nextTick();
    const element = root ?? doc.querySelector<HTMLElement>('.pl-document');
    const view = doc.defaultView;
    if (!element || !view || !element.matches('.pl-document') || element.getRootNode() !== doc) {
      throw new Error('印刷する帳票が見つかりません');
    }
    const generation = element.dataset.plGeneration;
    const checkTarget = () => {
      if (element.getRootNode() !== doc || element.dataset.plGeneration !== generation) {
        throw new Error('印刷対象が変更されました');
      }
    };
    await waitUntilReady(element, undefined, checkTarget);
    checkTarget();
    const css = element.dataset.plPageCss;
    if (!css) throw new Error('印刷する帳票の用紙設定が見つかりません');
    const style = claimPageStyle(doc);
    try {
      element.setAttribute('data-pl-print-target', '');
      style.update(
        css +
          '\n@media print { .pl-document:not([data-pl-print-target]) { display: none !important; } }',
      );
      view.print();
    } finally {
      element.removeAttribute('data-pl-print-target');
      style.release();
    }
  } finally {
    printing.delete(doc);
  }
}
