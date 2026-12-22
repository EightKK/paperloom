/** 帳票を表示する枠への合わせ方。page は用紙1ページ全体が枠に入る大きさ、width は枠の幅いっぱい。 */
export type FitMode = 'page' | 'width';

/** 画面の 1mm の px（CSS の 96dpi）。 */
export const PX_PER_MM = 96 / 25.4;

/** 枠の内側の大きさ（px）。 */
export interface FrameSize {
  readonly width: number;
  readonly height: number;
}

/**
 * 枠の大きさの変化を、拡大率の計算に使うのはこの px 以上変わったときだけ。拡大率を変えると端数で枠の大きさが
 * わずかに変わり、それでまた拡大率が変わる、という繰り返しを止めるため。
 */
const MIN_RESIZE_PX = 1;

/**
 * 拡大率の刻み。端数を切り捨てて、拡大した用紙が枠をわずかに超えないようにする。超えるとスクロールバーが
 * 出て枠が狭くなり、拡大率が下がってスクロールバーが消え、また広がる、と繰り返す。
 */
const ZOOM_STEPS = 1000;

/** 測った枠の大きさ。1px 未満の変化なら、前の大きさ（同じオブジェクト）を返す。 */
export function resizedFrame(previous: FrameSize, measured: FrameSize): FrameSize {
  const isMoved =
    Math.abs(previous.width - measured.width) >= MIN_RESIZE_PX ||
    Math.abs(previous.height - measured.height) >= MIN_RESIZE_PX;
  return isMoved ? measured : previous;
}

/** 用紙を枠に合わせる拡大率（画面だけ。印刷は原寸）。枠の大きさが分からないうちは 1。 */
export function fitZoom(
  frame: FrameSize,
  paper: { readonly widthMm: number; readonly heightMm: number },
  fit: FitMode,
): number {
  const byWidth = frame.width / (paper.widthMm * PX_PER_MM);
  const byHeight = frame.height / (paper.heightMm * PX_PER_MM);
  const value = Math.floor((fit === 'page' ? Math.min(byWidth, byHeight) : byWidth) * ZOOM_STEPS);
  return Number.isFinite(value) && value > 0 ? value / ZOOM_STEPS : 1;
}

/** これより幅の狭い用紙（ラベルなど）は、画面で見やすいように拡大して表示する。印刷には影響しない。 */
const SMALL_PAPER_WIDTH_MM = 120;
const SMALL_PAPER_ZOOM = 2;

/**
 * 画面に描くときの拡大率。用紙の幅が分からないとき（読み込み中）は拡大しない。
 *
 * @example previewZoomOf(50) // 2
 */
export function previewZoomOf(paperWidthMm: number | undefined): number {
  return (paperWidthMm ?? Infinity) < SMALL_PAPER_WIDTH_MM ? SMALL_PAPER_ZOOM : 1;
}
