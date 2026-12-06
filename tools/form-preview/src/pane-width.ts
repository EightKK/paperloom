/**
 * 左右の欄（帳票定義の一覧・部品の詳しい情報）の幅を決める計算。画面に依存しないのでテストできる。
 */

/** 欄の幅の下限（px）。これより狭いと、題名や値がほとんど読めなくなる。 */
export const MIN_PANE_WIDTH_PX = 180;

/** 欄の幅の上限（px）。広い画面でも、帳票を置く中央を潰さないための上限。 */
export const MAX_PANE_WIDTH_PX = 720;

/** 画面の幅のうち、1つの欄が使える割合の上限。中央に帳票を置く場所を残すため。 */
const MAX_PANE_RATIO = 0.4;

/** キーボード（←→）で幅を変えるときの1回の量（px）。 */
export const PANE_KEY_STEP_PX = 24;

/** 欄の幅を、下限・上限・画面の幅に合わせて丸める。 */
export function clampPaneWidth(widthPx: number, viewportWidthPx: number): number {
  const max = Math.max(
    MIN_PANE_WIDTH_PX,
    Math.min(MAX_PANE_WIDTH_PX, viewportWidthPx * MAX_PANE_RATIO),
  );
  if (!Number.isFinite(widthPx)) return MIN_PANE_WIDTH_PX;
  return Math.round(Math.min(max, Math.max(MIN_PANE_WIDTH_PX, widthPx)));
}

/**
 * ドラッグした量から、新しい幅を求める。
 * @param side 欄が左（境目を右へ動かすと広がる）か右（左へ動かすと広がる）か
 */
export function draggedPaneWidth(
  startWidthPx: number,
  startX: number,
  currentX: number,
  side: 'left' | 'right',
  viewportWidthPx: number,
): number {
  const deltaPx = currentX - startX;
  return clampPaneWidth(
    side === 'left' ? startWidthPx + deltaPx : startWidthPx - deltaPx,
    viewportWidthPx,
  );
}

/** 保存しておいた幅を読む。読めなければ既定の幅にする。 */
export function parseSavedWidth(
  text: string | null,
  defaultPx: number,
  viewportWidthPx: number,
): number {
  const value = Number(text);
  return clampPaneWidth(text === null || !(value > 0) ? defaultPx : value, viewportWidthPx);
}
