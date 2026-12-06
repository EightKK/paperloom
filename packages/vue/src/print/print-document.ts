import { waitUntilReady } from './readiness.js';

/**
 * 帳票の描画が終わるのを待ってから、ブラウザの印刷画面を開く。
 * 印刷画面の「PDFに保存」で、PDFとして保存することもできる。
 *
 * @param root 帳票の要素（PaperloomDocument の要素）。省略すると最初の帳票を使う
 *
 * @example
 * <button @click="printDocument()">印刷</button>
 */
export async function printDocument(root?: HTMLElement): Promise<void> {
  const element = root ?? document.querySelector<HTMLElement>('.pl-document');
  if (element === null) {
    throw new Error('印刷する帳票が見つかりません');
  }
  await waitUntilReady(element);
  window.print();
}
