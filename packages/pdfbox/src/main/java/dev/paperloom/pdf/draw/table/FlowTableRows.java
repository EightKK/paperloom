package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.draw.table.FlowTableCells.Cell;
import dev.paperloom.pdf.draw.table.FlowTableCells.Tier;
import dev.paperloom.pdf.draw.table.SpannedRowHeights.SpannedCell;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.values.RowStyles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 流し込み型の表（{@link FlowTable}）の行の高さを決める（列の見出しは {@link FlowTableHeader}）。行は行の間で改ページするので、高さを持ったまとまり
 * として並べる（1ページより高い行だけは {@link FlowTableRowSplit} でページごとの部分に分ける）。
 *
 * <p>2段の明細（下段 lower のある列がある表）では、1件の行を上段と下段に分け、下段のない列と横に結合した
 * セルは上下2段をつなぐ（HTML の rowspan="2"）。上段と下段の高さは {@link SpannedRowHeights} で決める。下段の列が
 * すべて結合したセルに入る行は、1段の行にする。
 *
 * <p>行の位置は、Chrome の行の上端から、行の上の罫線のうち行に入る分（罫線の半分）だけ下にずらして持つ
 * （見出しの高さに表の上の罫線を含めるため）。
 */
final class FlowTableRows {

  /**
   * 上段と下段の高さ（Chrome の行の高さ）と、上段の上端からの下段の文字・段の間の罫線の位置。
   *
   * @param upperPx 上段の行の高さ
   * @param lowerPx 下段の行の高さ
   * @param lowerContentTopPx 上段の行の上端から、下段の文字の上端まで
   * @param tierLineTopPx 上段の行の上端から、段の間の罫線の上端まで（線を引かないときは負）
   */
  private record TierLayout(double upperPx, double lowerPx, double lowerContentTopPx, double tierLineTopPx) {}

  /**
   * 行の上下の罫線のうち、Chrome の行の高さに入る分（罫線の半分か 0）。
   *
   * @param topPx 上の罫線の分。Java の行の位置では前の行（見出し）に含めているので、行の高さからは除く
   */
  private record RowEdges(double topPx, double bottomPx) {}

  private final JsonObject table;
  private final List<JsonObject> columns;
  private final FlowTableGrid grid;
  private final FlowTableCells cells;

  FlowTableRows(JsonObject table, List<JsonObject> columns, FlowTableGrid grid, FlowTableCells cells) {
    this.table = table;
    this.columns = columns;
    this.grid = grid;
    this.cells = cells;
  }

  /** 行の、罫線の位置を決めるもの。 */
  enum RowPosition {
    /** 列の見出しのすぐ下の行。 */
    BELOW_HEADER,
    /** グループごとの表の最初の行で、グループの見出しのないもの。上の罫線は前の表のもので、行の高さに入らない。 */
    TOP_OF_GROUP,
    /** ほかの行。 */
    MIDDLE
  }

  /**
   * 一覧の1件の行。last は、外枠の下の線を引く行か（outer の罫線の位置を決める）。グループのある表では、グループごとに
   * 外枠を閉じるので、last はグループの最後の行。
   */
  FlowTableRow body(Map<String, Object> data, RowPosition position, boolean last) {
    JsonObject rowStyle = RowStyles.find(table, data);
    TextStyle style = cells.bodyStyle(rowStyle);
    MergedCells merged = MergedCells.of(table, data);
    boolean twoTier = false;
    for (int index = 0; index < columns.size(); index++) {
      twoTier |= columns.get(index).has("lower") && !merged.covers(index);
    }
    List<Cell> row = new ArrayList<>();
    for (int index = 0; index < columns.size(); index++) {
      if (!merged.covers(index)) {
        boolean upper = twoTier && columns.get(index).has("lower");
        row.add(cells.upperBody(index, upper ? Tier.UPPER : Tier.BOTH, data, style));
      }
    }
    for (int index = 0; twoTier && index < columns.size(); index++) {
      if (columns.get(index).has("lower") && !merged.covers(index)) {
        row.add(cells.text(index, Tier.LOWER, columns.get(index).object("lower"), data, style));
      }
    }
    merged.cells().forEach(cell -> row.add(cells.merged(cell, data, style)));
    double minHeightMm =
        rowStyle != null && rowStyle.has("minHeightMm")
            ? rowStyle.number("minHeightMm")
            : table.number("minRowHeightMm", 0);
    RowEdges edges = edges(position, last);
    return twoTier
        ? twoTierBody(row, rowStyle, edges, last, minHeightMm)
        : singleBody(row, rowStyle, edges, last, minHeightMm);
  }

  /** グループの見出しの行。data はグループの最初の行の値。 */
  FlowTableRow groupHeader(Map<String, Object> data) {
    JsonObject header = table.object("group").object("header");
    Cell cell = cells.groupHeader(header, data);
    double bottom = grid.rowBottomBorderPx(false);
    return FlowTableRow.groupHeader(cell, grid.paddingPx() * 2 + cell.contentHeightPx() + bottom, bottom, header);
  }

  /** 一覧が空のときの文言（emptyText）の行。 */
  FlowTableRow empty() {
    Cell cell = cells.empty();
    return FlowTableRow.single(
        List.of(cell),
        grid.paddingPx() * 2 + cell.contentHeightPx() + grid.rowBottomBorderPx(true),
        true,
        grid.rowBottomBorderPx(true),
        null);
  }

  private RowEdges edges(RowPosition position, boolean last) {
    double half = grid.borderPx() / 2;
    return switch (grid.borders()) {
      case "all", "horizontal" -> new RowEdges(position == RowPosition.TOP_OF_GROUP ? 0 : half, half);
      case "outer" -> new RowEdges(position == RowPosition.BELOW_HEADER ? half : 0, last ? half : 0);
      default -> new RowEdges(0, 0);
    };
  }

  private FlowTableRow singleBody(
      List<Cell> row, JsonObject rowStyle, RowEdges edges, boolean last, double minHeightMm) {
    double content = row.stream().mapToDouble(Cell::contentHeightPx).max().orElse(0);
    double inner = grid.paddingPx() * 2 + content;
    // 最低の高さは、Chrome の行の高さ（罫線の半分を含む）で比べる。
    double shortage = LineMetrics.mmToLayoutUnit(minHeightMm) - (edges.topPx() + inner + edges.bottomPx());
    double bottom = grid.rowBottomBorderPx(last);
    return FlowTableRow.single(row, inner + Math.max(shortage, 0) + bottom, false, bottom, rowStyle);
  }

  /** 2段の明細の1件。 */
  private FlowTableRow twoTierBody(
      List<Cell> row, JsonObject rowStyle, RowEdges edges, boolean last, double minHeightMm) {
    double top = edges.topPx();
    TierLayout layout = tierLayout(row, edges, LineMetrics.mmToLayoutUnit(minHeightMm / 2));
    double height = layout.upperPx() + layout.lowerPx() - top - edges.bottomPx() + grid.rowBottomBorderPx(last);
    return new FlowTableRow(
        row,
        height,
        false,
        grid.rowBottomBorderPx(last),
        rowStyle,
        layout.upperPx() - top,
        layout.lowerContentTopPx() - top,
        layout.tierLineTopPx() < 0 ? -1 : layout.tierLineTopPx() - top,
        null);
  }

  /** @param minTierPx 上段と下段のそれぞれの、最低の高さ */
  private TierLayout tierLayout(List<Cell> row, RowEdges edges, double minTierPx) {
    double upper = 0;
    double lower = 0;
    double spanning = -1;
    for (Cell cell : row) {
      switch (cell.tier()) {
        case UPPER -> upper = Math.max(upper, cell.contentHeightPx());
        case LOWER -> lower = Math.max(lower, cell.contentHeightPx());
        case BOTH -> spanning = Math.max(spanning, cell.contentHeightPx());
      }
    }
    double padding = grid.paddingPx();
    double tier = grid.tierBorderHalfPx();
    double[] tiers = {
      Math.max(edges.topPx() + padding * 2 + upper + tier, minTierPx),
      Math.max(tier + padding * 2 + lower + edges.bottomPx(), minTierPx)
    };
    if (spanning >= 0) {
      double height = edges.topPx() + padding * 2 + spanning + edges.bottomPx();
      tiers = SpannedRowHeights.distribute(tiers, List.of(new SpannedCell(0, 2, height)));
    }
    return new TierLayout(tiers[0], tiers[1], tiers[0] + tier + padding, tier > 0 ? tiers[0] - tier : -1);
  }
}
