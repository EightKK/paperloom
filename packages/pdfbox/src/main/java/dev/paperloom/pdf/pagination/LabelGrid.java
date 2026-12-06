package dev.paperloom.pdf.pagination;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;

/**
 * ラベル用紙の面の並び。core の definition/geometry.ts の labelPositionOf・labelPitchOf と同じ計算。
 *
 * @param pitchXMm 左のラベルの左端から、右隣のラベルの左端までの距離
 * @param pitchYMm 上のラベルの上端から、下のラベルの上端までの距離
 * @param offsetXMm 描ける領域の左端から、最初のラベルの左端までの距離
 * @param offsetYMm 描ける領域の上端から、最初のラベルの上端までの距離
 * @param down 上から下へ並べて次の列へ進むか（false なら左から右へ並べて次の行へ）
 */
public record LabelGrid(
    int columns,
    int rows,
    double labelWidthMm,
    double labelHeightMm,
    double pitchXMm,
    double pitchYMm,
    double offsetXMm,
    double offsetYMm,
    boolean down) {

  public static LabelGrid of(JsonObject pagination) {
    double width = pagination.number("labelWidthMm");
    double height = pagination.number("labelHeightMm");
    return new LabelGrid(
        pagination.integer("columns", 1),
        pagination.integer("rows", 1),
        width,
        height,
        pagination.number("pitchXMm", width),
        pagination.number("pitchYMm", height),
        pagination.number("offsetXMm", Defaults.LABEL_OFFSET_MM),
        pagination.number("offsetYMm", Defaults.LABEL_OFFSET_MM),
        "down".equals(pagination.string("order", Defaults.LABEL_ORDER)));
  }

  public int perSheet() {
    return columns * rows;
  }

  /** index 番目（0から）の面の左上の位置 [x, y]。描ける領域の左上からの距離。 */
  public double[] positionOf(int index) {
    int column = down ? index / rows : index % columns;
    int row = down ? index % rows : index / columns;
    return new double[] {offsetXMm + column * pitchXMm, offsetYMm + row * pitchYMm};
  }

  /** 全部の面を囲む範囲の右端と下端 [x, y]。描ける領域の左上からの距離（core の labelGridExtentOf と同じ）。 */
  public double[] extentMm() {
    // 最後の面は、並べる順によらず右下の面になる。
    double[] last = positionOf(perSheet() - 1);
    return new double[] {last[0] + labelWidthMm, last[1] + labelHeightMm};
  }
}
