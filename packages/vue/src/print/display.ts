/**
 * 帳票が表示されているか（大きさを計れるか）を調べる。
 * display: none の中（v-show で隠したタブなど）では、どの要素の大きさも 0 になる。そのまま計ると、文字は
 * どれも枠に収まったことになり、縮小もはみ出しの診断もされないまま描画の完了と取り違える。
 */

/** 要素が表示されているか。display: none の中と、文書から外れているときは false。 */
export function isDisplayed(element: Element): boolean {
  return element.getClientRects().length > 0;
}

/**
 * 隠れている要素が表示されたら、1回だけ callback を呼ぶ。
 *
 * @returns 待つのをやめる関数
 */
export function whenDisplayed(element: Element, callback: () => void): () => void {
  const observer = new ResizeObserver(() => {
    if (!isDisplayed(element)) return;
    observer.disconnect();
    callback();
  });
  observer.observe(element);
  return () => observer.disconnect();
}
