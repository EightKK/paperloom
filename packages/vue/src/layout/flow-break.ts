import type { Component, Placement } from '@paperloom/core';

/** 帳票の本体（body）の場所（JSON Pointer）。 */
export const BODY_PATH = '/body';

/**
 * flow の帳票で、途中で改ページせずに1つの塊として扱う部品か。Java の描画（FlowLayout）と同じ規則にする。
 * - 高さを決めない stack は中の部品を1つずつ流し込み、table は行の間で、spacer はどこでも改ページできる
 * - それ以外（box・row・text・image・barcode・rule・高さを決めた stack）は途中で分けず、
 *   ページに入らなければ次のページへ送る（1ページより高ければ、次のページの先頭から描いて続きを切る）
 * - body の stack は、高さを決めていても中を流し込む（Java も body の stack は heightMm を見ない）
 *
 * 改ページは stack の子（flow の body を含む）の間で起きる。row・box の子は親ごと送られるので対象にしない。
 *
 * @param placement 部品の置き場所
 * @param path 部品の場所（JSON Pointer）。body かどうかを見分ける
 * @example keepsTogetherInFlow({ type: 'stack', heightMm: 30, children: [] }, 'stack', '/body/children/0') // true
 */
export function keepsTogetherInFlow(
  component: Component,
  placement: Placement,
  path: string,
): boolean {
  if (placement !== 'stack') {
    return false;
  }
  switch (component.type) {
    case 'stack':
      return path !== BODY_PATH && component.heightMm !== undefined;
    case 'table':
    case 'spacer':
      return false;
    default:
      return true;
  }
}
