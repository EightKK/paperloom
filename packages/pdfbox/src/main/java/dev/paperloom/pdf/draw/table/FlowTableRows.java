package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.draw.table.FlowTableCells.Cell;
import dev.paperloom.pdf.draw.table.FlowTableCells.Tier;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.values.RowStyles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 流し込み型の表（{@link FlowTable}）の見出しと行の高さを決める。行は行の間で改ページするので、高さを持ったまとまり
 * として並べる（1ページより高い行だけは {@link FlowTableRowSplit} でページごとの部分に分ける）。
 *
 * <p>2段の明細（下段 lower のある列がある表）では、見出しと1件の行を上段と下段に分け、下段のない列は上下2段を
 * つなぐ（HTML の rowspan="2"）。上段と下段の高さは {@link TierHeights} で決める。
 *
 * <p>行の位置は、Chrome の行の上端から、行の上の罫線のうち行に入る分（罫線の半分）だけ下にずらして持つ
 * （見出しの高さに表の上の罫線を含めるため）。
 */
final class FlowTableRows {

  /**
   * 上段と下段の高さ（Chrome の行の高さ）と、上段の上端からの下段の文字・段の間の罫線の位置。
   *
   * @param heights 上段と下段の行の高さ
   * @param lowerContentTopPx 上段の行の上端から、下段の文字の上端まで
   * @param tierLineTopPx 上段の行の上端から、段の間の罫線の上端まで（線を引かないときは負）
   */
  private record TierLayout(TierHeights heights, double lowerContentTopPx, double tierLineTopPx) {}

  private final JsonObject table;
  private final List<JsonObject> columns;
  private final FlowTableGrid grid;
  private final FlowTableCells cells;
  private final boolean twoTier;

  FlowTableRows(JsonObject table, List<JsonObject> columns, FlowTableGrid grid, FlowTableCells cells) {
    this.table = table;
    this.columns = columns;
    this.grid = grid;
    this.cells = cells;
    this.twoTier = columns.stream().anyMatch(column -> column.has("lower"));
  }

  /** 見出しの行。 */
  FlowTableRow header() {
    return twoTier ? twoTierHeader() : singleHeader();
  }

  /**
   * 一覧の1件の行。first・last は、列の見出しのすぐ下の行か、外枠の下の線を引く行か（outer の罫線の位置を決める）。
   * グループのある表では、グループごとに外枠を閉じるので、last はグループの最後の行。
   */
  FlowTableRow body(Map<String, Object> data, boolean first, boolean last) {
    return twoTier ? twoTierBody(data, first, last) : singleBody(data, last);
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

  private FlowTableRow singleHeader() {
    TextStyle style = cells.headerStyle();
    List<Cell> row = new ArrayList<>();
    double content = 0;
    for (int index = 0; index < columns.size(); index++) {
      Cell cell = cells.header(index, Tier.BOTH, columns.get(index), style);
      row.add(cell);
      content = Math.max(content, cell.contentHeightPx());
    }
    double top = grid.headerBorderPx();
    double bottom = grid.headerBorderPx();
    return FlowTableRow.single(row, top + grid.paddingPx() * 2 + content + bottom, false, bottom, null);
  }

  private FlowTableRow singleBody(Map<String, Object> data, boolean last) {
    JsonObject rowStyle = RowStyles.find(table, data);
    TextStyle style = cells.bodyStyle(rowStyle);
    List<Cell> row = new ArrayList<>();
    double content = 0;
    for (int index = 0; index < columns.size(); index++) {
      Cell cell = cells.upperBody(index, Tier.BOTH, data, style);
      row.add(cell);
      content = Math.max(content, cell.contentHeightPx());
    }
    double bottom = grid.rowBottomBorderPx(last);
    return FlowTableRow.single(row, grid.paddingPx() * 2 + content + bottom, false, bottom, rowStyle);
  }

  /** 列の順に、上段か上下2段をつないだセルを並べた後に、下段のセルを並べる。 */
  private List<Cell> twoTierHeaderCells() {
    TextStyle style = cells.headerStyle();
    List<Cell> row = new ArrayList<>();
    for (int index = 0; index < columns.size(); index++) {
      JsonObject column = columns.get(index);
      row.add(cells.header(index, column.has("lower") ? Tier.UPPER : Tier.BOTH, column, style));
    }
    for (int index = 0; index < columns.size(); index++) {
      if (columns.get(index).has("lower")) {
        row.add(cells.header(index, Tier.LOWER, columns.get(index).object("lower"), style));
      }
    }
    return row;
  }

  /**
   * 2段の見出し。見出しの上下の罫線（none のほかは、表の外枠か見出しの下の線）は、半分がセルに入る。見出しの高さには、
   * Java の行の位置の持ち方に合わせて、表の上の罫線の外側の半分と、最初の行に入る見出しの下の罫線の半分も含める。
   */
  private FlowTableRow twoTierHeader() {
    List<Cell> row = twoTierHeaderCells();
    double edge = "none".equals(grid.borders()) ? 0 : grid.borderPx() / 2;
    TierLayout layout = tierLayout(row, edge, edge);
    double height = edge + layout.heights().upperPx() + layout.heights().lowerPx() + edge;
    return new FlowTableRow(
        row,
        height,
        false,
        grid.headerBorderPx(),
        null,
        edge + layout.heights().upperPx(),
        edge + layout.lowerContentTopPx(),
        layout.tierLineTopPx() < 0 ? -1 : edge + layout.tierLineTopPx(),
        null);
  }

  /** 2段の明細の1件。上の罫線の半分（top）は、Java の行の位置では前の行（見出し）に含めているので、行の高さから除く。 */
  private FlowTableRow twoTierBody(Map<String, Object> data, boolean first, boolean last) {
    JsonObject rowStyle = RowStyles.find(table, data);
    TextStyle style = cells.bodyStyle(rowStyle);
    List<Cell> row = new ArrayList<>();
    for (int index = 0; index < columns.size(); index++) {
      row.add(cells.upperBody(index, columns.get(index).has("lower") ? Tier.UPPER : Tier.BOTH, data, style));
    }
    for (int index = 0; index < columns.size(); index++) {
      if (columns.get(index).has("lower")) {
        row.add(cells.text(index, Tier.LOWER, columns.get(index).object("lower"), data, style));
      }
    }
    double half = grid.borderPx() / 2;
    double top = switch (grid.borders()) {
      case "all", "horizontal" -> half;
      case "outer" -> first ? half : 0;
      default -> 0;
    };
    double bottom = switch (grid.borders()) {
      case "all", "horizontal" -> half;
      case "outer" -> last ? half : 0;
      default -> 0;
    };
    TierLayout layout = tierLayout(row, top, bottom);
    double height = layout.heights().upperPx() + layout.heights().lowerPx() - top - bottom + grid.rowBottomBorderPx(last);
    return new FlowTableRow(
        row,
        height,
        false,
        grid.rowBottomBorderPx(last),
        rowStyle,
        layout.heights().upperPx() - top,
        layout.lowerContentTopPx() - top,
        layout.tierLineTopPx() < 0 ? -1 : layout.tierLineTopPx() - top,
        null);
  }

  /**
   * @param top 上段の行の上の罫線のうち、行に入る分
   * @param bottom 下段の行の下の罫線のうち、行に入る分
   */
  private TierLayout tierLayout(List<Cell> row, double top, double bottom) {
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
    TierHeights heights =
        TierHeights.distribute(
            top + padding * 2 + upper + tier,
            tier + padding * 2 + lower + bottom,
            spanning < 0 ? 0 : top + padding * 2 + spanning + bottom);
    return new TierLayout(
        heights, heights.upperPx() + tier + padding, tier > 0 ? heights.upperPx() - tier : -1);
  }
}
