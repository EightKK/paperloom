/** 数値に単位を付けて CSS の値にする。単位を付け忘れる誤りを防ぐため、直接文字列を組み立てない。 */

export function mm(valueMm: number): string {
  return `${valueMm}mm`;
}

export function pt(valuePt: number): string {
  return `${valuePt}pt`;
}
