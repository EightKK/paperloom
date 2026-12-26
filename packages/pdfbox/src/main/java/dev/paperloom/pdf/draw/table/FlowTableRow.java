package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.draw.table.FlowTableCells.Cell;
import dev.paperloom.pdf.json.JsonObject;
import java.util.List;

/**
 * 流し込み型の表（{@link FlowTable}）の1行（2段の明細では上段と下段を合わせた1件）。cells は列の順（空の表の文言の
 * 行は1セル）。style は行の書式（rowStyles）で、なければ null。upperHeightPx は2段の明細の上段の高さ（段の間の罫線の
 * 半分まで。2段の明細でなければ 0）、lowerContentTopPx は行の上端から下段の文字の上端まで、tierLineTopPx は行の上端
 * から段の間の罫線の上端まで（線がなければ負）。groupHeader はグループの見出しの行の指定（group の header）で、ほかの行では null。
 */
record FlowTableRow(
    List<Cell> cells,
    double heightPx,
    boolean spanning,
    double bottomBorderPx,
    JsonObject style,
    double upperHeightPx,
    double lowerContentTopPx,
    double tierLineTopPx,
    JsonObject groupHeader) {

  static FlowTableRow single(List<Cell> cells, double heightPx, boolean spanning, double bottomBorderPx, JsonObject style) {
    return new FlowTableRow(cells, heightPx, spanning, bottomBorderPx, style, 0, 0, -1, null);
  }

  /** グループの見出しの行。cell は表の幅いっぱいの1セル。 */
  static FlowTableRow groupHeader(Cell cell, double heightPx, double bottomBorderPx, JsonObject header) {
    return new FlowTableRow(List.of(cell), heightPx, true, bottomBorderPx, null, 0, 0, -1, header);
  }
}
