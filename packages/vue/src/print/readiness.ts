import { isDisplayed } from './display.js';

/**
 * 描画の完了を待つための関数。フォントと画像の読み込み、文字の縮小の計算が終わってから印刷する。
 * 完了した帳票の要素には data-pl-ready="true" が付く。サーバー側のヘッドレスブラウザも、
 * この属性を待ってからPDFにする。
 */

export const READY_ATTRIBUTE = 'data-pl-ready';

/** 描画の完了を確かめる間隔（ms）。人が待ちを感じない短さにする。 */
const POLL_INTERVAL_MS = 50;

/** フォントと、要素の中の画像の読み込みを待つ。読み込みに失敗した画像は待たない。 */
export async function waitForAssets(root: HTMLElement): Promise<void> {
  // 文字の範囲ごとに分かれたWebフォントは、レイアウトで文字が使われたときに読み込みが始まる。
  // 先にレイアウトを確定させてから、読み込みの完了を待つ。
  void root.offsetHeight;
  await root.ownerDocument.fonts?.ready;
  const images = Array.from(root.querySelectorAll('img'));
  await Promise.all(images.map(decodeImage));
}

/** 画像の読み込みを待つ。decode を持たない環境や、読み込みに失敗した画像では待たない。 */
function decodeImage(image: HTMLImageElement): Promise<void> {
  if (typeof image.decode !== 'function') {
    return Promise.resolve();
  }
  return image.decode().catch(() => undefined);
}

/** 次の描画のタイミングまで待つ。計算結果が画面に反映されるのを待つために使う。 */
export function nextFrame(): Promise<void> {
  return new Promise((resolve) => requestAnimationFrame(() => resolve()));
}

/** 帳票の要素が描画を終えるまで待つ。timeoutMs を過ぎたら例外を投げる。 */
export async function waitUntilReady(
  root: HTMLElement,
  timeoutMs = 10_000,
  checkTarget?: () => void,
): Promise<void> {
  const startedAt = Date.now();
  while (root.getAttribute(READY_ATTRIBUTE) !== 'true') {
    checkTarget?.();
    if (Date.now() - startedAt > timeoutMs) {
      throw new Error(
        isDisplayed(root)
          ? '帳票の描画が終わりませんでした'
          : '帳票が表示されていないため、描画を終えられません',
      );
    }
    await new Promise((resolve) => setTimeout(resolve, POLL_INTERVAL_MS));
  }
}
