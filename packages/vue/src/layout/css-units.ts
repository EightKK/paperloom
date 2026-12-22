/** CSS の長さの単位。mm・pt は数値に単位を付けて CSS の値にする。単位を付け忘れる誤りを防ぐため、直接文字列を組み立てない。 */

/** 1px あたりの mm（CSS の 96dpi）。計った大きさを用紙の上の長さに戻すときに使う。 */
export const MM_PER_PX = 25.4 / 96;

export function mm(valueMm: number): string {
  return `${valueMm}mm`;
}

export function pt(valuePt: number): string {
  return `${valuePt}pt`;
}
