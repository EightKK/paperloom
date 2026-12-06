import { isTwoDimensional, type BarcodeComponent, type BarcodeResult } from '@paperloom/core';

/**
 * moduleMm で描くバーコードの大きさ。枠いっぱいに引き伸ばさず、モジュールの幅をその長さにして枠の中央に置く。
 * 1次元バーコードと PDF417 は幅だけを決め、高さは枠に合わせる（Java の BarcodeDrawer と同じ）。
 */
export type BarcodeModuleBox =
  | { readonly kind: 'fit'; readonly widthMm: number; readonly heightMm: number | undefined }
  | { readonly kind: 'overflow'; readonly message: string };

/** 大きさを比べるときの許容差（mm）。小数の誤差で収まる大きさを収まらないとしないため。 */
const FIT_TOLERANCE_MM = 1e-6;

/**
 * @returns moduleMm がない・バーコードにできなかったときは undefined
 */
export function barcodeModuleBox(
  node: BarcodeComponent,
  result: BarcodeResult,
): BarcodeModuleBox | undefined {
  if (node.moduleMm === undefined || !result.ok) {
    return undefined;
  }
  // 回す部品（90・270 度）は、回す前の中身の幅と高さが入れ替わる。
  const isTurned = node.rotateDeg === 90 || node.rotateDeg === 270;
  const frameWidthMm = (isTurned ? node.heightMm : node.widthMm) ?? 0;
  const frameHeightMm = (isTurned ? node.widthMm : node.heightMm) ?? 0;
  const widthMm = result.widthModules * node.moduleMm;
  const heightMm = isTwoDimensional(node.symbology)
    ? result.heightModules * node.moduleMm
    : undefined;
  if (
    widthMm > frameWidthMm + FIT_TOLERANCE_MM ||
    (heightMm !== undefined && heightMm > frameHeightMm + FIT_TOLERANCE_MM)
  ) {
    return {
      kind: 'overflow',
      message: `moduleMm ${node.moduleMm} mm では枠に収まりません（必要な幅 ${widthMm.toFixed(1)}mm、枠の幅 ${frameWidthMm.toFixed(1)}mm）`,
    };
  }
  return { kind: 'fit', widthMm, heightMm };
}
