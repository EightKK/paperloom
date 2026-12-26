/**
 * 表示の文字。下段（lower、2段の明細）のある列は [上段, 下段] の組で、両方を1つのセルとして比べる
 * （コードと名前を上下に出す列で、片方だけが前の行と同じでも隠さないようにするため）。
 * 横に結合したセルの範囲に入って、その列の値を描かないセルは null。
 */
export type RepeatedCellText = string | readonly string[] | null;

/**
 * 固定行数の表（fixedTable）の列の hideRepeated で、表示しないセルを決める。1ページ分の行を渡す。
 *
 * - hideRepeated の列で、前の行と同じ表示の文字なら隠す（品名や日付の繰り返しを消す）
 * - ページの最初の行は隠さない（ページだけを見ても値が分かるように）
 * - 左にある hideRepeated の列のどれかを表示した行では、同じ文字でも表示する（得意先が変わったら日付も出す）
 * - 空のセルは隠さない。空のセルは「表示した」ものとして扱い、続く列は表示する
 * - 下段のある列は、上段と下段の両方が前の行と同じときに隠し、両方が空のときに空のセルとして扱う
 * - 横に結合したセルの範囲に入る列（null）は、別の値を「表示した」ものとして扱う。同じ行の続く列と、次の行のその列は表示する
 *
 * @param hideRepeated 列ごとの hideRepeated
 * @param rows 行ごと・列ごとの、表示する文字（書式を当てた後。バーコードの列は値。下段のある列は [上段, 下段]）
 * @returns 行ごと・列ごとの、隠すかどうか（下段のある列は上段と下段をまとめて隠す）
 * @example findRepeatedCells([true, false], [['A', '1'], ['A', '2']]) // [[false, false], [true, false]]
 */
export function findRepeatedCells(
  hideRepeated: readonly boolean[],
  rows: readonly (readonly RepeatedCellText[])[],
): boolean[][] {
  return rows.map((cells, rowIndex) => {
    const previous = rowIndex === 0 ? undefined : rows[rowIndex - 1];
    let isGroupContinued = previous !== undefined;
    return cells.map((text, columnIndex) => {
      if (hideRepeated[columnIndex] !== true) {
        return false;
      }
      const isHidden =
        isGroupContinued && !isEmptyCell(text) && isSameCell(text, previous?.[columnIndex]);
      isGroupContinued = isHidden;
      return isHidden;
    });
  });
}

function partsOf(text: string | readonly string[]): readonly string[] {
  return typeof text === 'string' ? [text] : text;
}

function isEmptyCell(text: RepeatedCellText): boolean {
  return text !== null && partsOf(text).every((part) => part === '');
}

function isSameCell(text: RepeatedCellText, previous: RepeatedCellText | undefined): boolean {
  if (text === null || previous === null || previous === undefined) return false;
  const parts = partsOf(text);
  const previousParts = partsOf(previous);
  return (
    parts.length === previousParts.length &&
    parts.every((part, index) => part === previousParts[index])
  );
}
