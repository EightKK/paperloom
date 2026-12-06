import type { Selection } from '../form-selection.js';

/**
 * 帳票の見本の画面で使う値。画面のコンポーネントは表示だけにし、値の決め方はここでテストする。
 */

/** これより幅の狭い用紙（ラベルなど）は、画面で見やすいように拡大して表示する。印刷には影響しない。 */
const SMALL_PAPER_WIDTH_MM = 120;
const SMALL_PAPER_ZOOM = 2;

/**
 * 今の帳票・版・データで、サーバ（Java）が作る PDF の場所（画面からの相対パス。apiUrl に渡す）。
 * 試し刷りのデータを選んでいないときは作れないので undefined。
 *
 * @example samplesPdfPath(selection, 0) // 'api/samples/pdf?form=itemLabel&version=2&dataset=batch&labelSkip=0'
 */
export function samplesPdfPath(
  selection: Selection | undefined,
  labelSkip: number,
): string | undefined {
  if (selection === undefined || selection.datasetId === undefined) return undefined;
  const params = new URLSearchParams({
    form: selection.form.id,
    version: String(selection.version),
    dataset: selection.datasetId,
    labelSkip: String(labelSkip),
  });
  return `api/samples/pdf?${params.toString()}`;
}

/**
 * 画面に描くときの拡大率。用紙の幅が分からないとき（読み込み中）は拡大しない。
 *
 * @example previewZoomOf(50) // 2
 */
export function previewZoomOf(paperWidthMm: number | undefined): number {
  return (paperWidthMm ?? Infinity) < SMALL_PAPER_WIDTH_MM ? SMALL_PAPER_ZOOM : 1;
}
