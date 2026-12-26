package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.table.FlowTableHeader.TierLine;
import dev.paperloom.pdf.draw.table.FlowTableHeader.VerticalGap;
import dev.paperloom.pdf.draw.text.TextDrawer;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.Units;
import java.util.List;

/**
 * 流し込み型の表（{@link FlowTable}）の列の位置と罫線。HTML の表（border-collapse）と同じく、罫線の半分はセルの中に入る。
 * 罫線の太さは px（1/96 インチ）の整数に丸める（1px 未満は 1px。Chrome の印刷と同じ）。長さは px。
 */
final class FlowTableGrid {

  /** 1次元バーコードの列で、左右に足す余白（mm）。 */
  static final double LINEAR_BARCODE_EXTRA_MM = 1;

  private final List<JsonObject> columns;
  private final double widthPx;
  private final String borders;
  private final String verticalAlign;
  private final double paddingPx;
  private final double borderPx;
  private final double[] columnXs;
  private final String lineColor;

  FlowTableGrid(JsonObject table, List<JsonObject> columns, double widthPx) {
    this.columns = columns;
    this.widthPx = widthPx;
    this.borders = table.string("borders", Defaults.TABLE_BORDERS);
    this.verticalAlign = table.string("verticalAlign", Defaults.VERTICAL_ALIGN);
    this.paddingPx = LineMetrics.mmToLayoutUnit(table.number("cellPaddingMm", Defaults.TABLE_CELL_PADDING_MM));
    this.borderPx = "none".equals(borders) ? 0 : snapBorder(Units.mmToPx(table.number("lineMm", Defaults.LINE_MM)));
    this.columnXs = columnPositions();
    this.lineColor = table.string("lineColor", Defaults.TABLE_LINE_COLOR);
  }

  /** 罫線の太さを px の整数にする。1px 未満は 1px、それ以上は切り捨て。 */
  private static double snapBorder(double px) {
    return px < 1 ? 1 : Math.floor(px);
  }

  /**
   * 列の境目の位置（px）。左右の外側に縦の罫線があるとき（all・outer）は、外側の罫線の半分が表の幅に
   * 含まれるので、列はその内側（左右に罫線の半分ずつ狭めた幅）を分ける（border-collapse の規則）。
   */
  private double[] columnPositions() {
    double total = 0;
    for (JsonObject column : columns) {
      total += column.number("weight");
    }
    double edge = "all".equals(borders) || "outer".equals(borders) ? borderPx / 2 : 0;
    double inner = widthPx - edge * 2;
    double[] xs = new double[columns.size() + 1];
    xs[0] = edge;
    double sum = 0;
    for (int index = 0; index < columns.size(); index++) {
      sum += columns.get(index).number("weight");
      xs[index + 1] = edge + LineMetrics.toLayoutUnit(inner * sum / total);
    }
    return xs;
  }

  /** 罫線の引き方（all・horizontal・outer・none）。 */
  String borders() {
    return borders;
  }

  double widthPx() {
    return widthPx;
  }

  double borderPx() {
    return borderPx;
  }

  double paddingPx() {
    return paddingPx;
  }

  /**
   * セルの中身の上端の位置（verticalAlign）。
   *
   * @param topPx セルの、余白を除いた範囲の上端
   * @param bottomPx セルの、余白を除いた範囲の下端
   */
  double contentTopPx(double topPx, double bottomPx, double contentHeightPx) {
    return topPx + TextDrawer.verticalOffsetPx(verticalAlign, Math.max(bottomPx - topPx - contentHeightPx, 0));
  }

  /** 列の左端の位置（px）。index が列の数なら表の右端。 */
  double columnXPx(int index) {
    return columnXs[index];
  }

  /** 見出しの上下の罫線の太さ（none なら 0）。 */
  double headerBorderPx() {
    return "none".equals(borders) ? 0 : borderPx;
  }

  /** 列 column から endColumn の前までの中で、文字を置ける幅（px）。罫線の半分と左右の余白を除く。 */
  double contentWidthPx(int column, int endColumn, boolean linearBarcode) {
    double width = columnXs[endColumn] - columnXs[column];
    double inset = paddingPx * 2 + verticalBorderInsetPx(column, true) + verticalBorderInsetPx(endColumn - 1, false);
    if (linearBarcode) {
      inset += LineMetrics.mmToLayoutUnit(LINEAR_BARCODE_EXTRA_MM) * 2;
    }
    return Math.max(width - inset, 0);
  }

  /** 表の幅いっぱいのセル（emptyText とグループの見出し）で、文字を置ける幅（px）。 */
  double spanningContentWidthPx() {
    return widthPx
        - paddingPx * 2
        - verticalBorderInsetPx(0, true)
        - verticalBorderInsetPx(columns.size() - 1, false);
  }

  /** セルの左（left）か右の縦の罫線のうち、セルの中に入る幅（罫線の半分）。 */
  double verticalBorderInsetPx(int columnIndex, boolean left) {
    boolean edge = left ? columnIndex == 0 : columnIndex == columns.size() - 1;
    if ("all".equals(borders) || ("outer".equals(borders) && edge)) {
      return borderPx / 2;
    }
    return 0;
  }

  /** 行の下の罫線の太さ。outer では最後の行だけが表の外枠を持つ。 */
  double rowBottomBorderPx(boolean last) {
    return switch (borders) {
      case "all", "horizontal" -> borderPx;
      case "outer" -> last ? borderPx : 0;
      default -> 0;
    };
  }

  /** 上段と下段の間の罫線のうち、片方の段に入る分（罫線の半分）。線を引くのは all と horizontal だけ。 */
  double tierBorderHalfPx() {
    return "all".equals(borders) || "horizontal".equals(borders) ? borderPx / 2 : 0;
  }

  /**
   * 横の罫線（上端と太さ）と、all なら縦の罫線を描く。
   *
   * @param lines 横の罫線の上端（mm）と太さ（px）。outer では、1つ目が外枠の上の線、2つ目が見出しの下の線、その後が
   *     グループごとの下の線
   * @param gaps 列をまたぐセルの、列の間の縦の罫線を引かない範囲（位置は表の上端から）
   * @param closed 行の境で終わるか。outer で、行の途中で分けたページ（false）には外枠の下の線を引かない
   */
  void drawBorders(
      Canvas canvas,
      List<double[]> lines,
      List<VerticalGap> gaps,
      double leftMm,
      double topMm,
      double bottomMm,
      boolean closed) {
    if ("none".equals(borders)) {
      return;
    }
    double widthMm = Units.pxToMm(widthPx);
    if ("outer".equals(borders)) {
      // 外枠と見出しの下の線だけ。
      double border = Units.pxToMm(borderPx);
      canvas.fillRect(new Rect(leftMm, topMm, widthMm, border), lineColor);
      if (closed) {
        canvas.fillRect(new Rect(leftMm, bottomMm - border, widthMm, border), lineColor);
      }
      canvas.fillRect(new Rect(leftMm - border / 2, topMm, border, bottomMm - topMm), lineColor);
      canvas.fillRect(new Rect(leftMm + widthMm - border / 2, topMm, border, bottomMm - topMm), lineColor);
      for (double[] line : lines.subList(1, lines.size())) {
        // 最後のグループの下の線は、外枠の下の線として引いてある。重ねて引くと、角の色が濃くなる。
        if (closed && line != lines.get(1) && line[0] + border * 1.5 > bottomMm) {
          continue;
        }
        canvas.fillRect(new Rect(leftMm, line[0], widthMm, Units.pxToMm(line[1])), lineColor);
      }
      return;
    }
    for (double[] line : lines) {
      canvas.fillRect(new Rect(leftMm, line[0], widthMm, Units.pxToMm(line[1])), lineColor);
    }
    if ("all".equals(borders)) {
      for (int index = 0; index < columnXs.length; index++) {
        int boundary = index;
        List<VerticalGap> crossing =
            gaps.stream().filter(gap -> gap.column() < boundary && boundary < gap.endColumn()).toList();
        drawVertical(canvas, leftMm + Units.pxToMm(columnXs[index]), topMm, bottomMm, crossing);
      }
    }
  }

  /** 縦の罫線を、gaps（上から順）の範囲を除いて引く。 */
  private void drawVertical(Canvas canvas, double centerMm, double topMm, double bottomMm, List<VerticalGap> gaps) {
    double border = Units.pxToMm(borderPx);
    double top = topMm;
    for (VerticalGap gap : gaps) {
      double gapTop = topMm + Units.pxToMm(gap.topPx());
      if (gapTop > top) {
        canvas.fillRect(new Rect(centerMm - border / 2, top, border, gapTop - top), lineColor);
      }
      top = topMm + Units.pxToMm(gap.bottomPx());
    }
    if (bottomMm > top) {
      canvas.fillRect(new Rect(centerMm - border / 2, top, border, bottomMm - top), lineColor);
    }
  }

  /**
   * 段の間の罫線。縦の罫線がある（all）ときは、その半分まで延ばして継ぎ目を埋める。
   *
   * @param tierLines 線の範囲と、表の上端からの位置
   */
  void drawTierLines(Canvas canvas, List<TierLine> tierLines, double leftMm, double topMm) {
    double border = Units.pxToMm(borderPx);
    double extend = "all".equals(borders) ? border / 2 : 0;
    for (TierLine line : tierLines) {
      double from = leftMm + Units.pxToMm(columnXs[line.run().first()]) - extend;
      double width = Units.pxToMm(columnXs[line.run().end()] - columnXs[line.run().first()]) + extend * 2;
      canvas.fillRect(new Rect(from, topMm + Units.pxToMm(line.topPx()), width, border), lineColor);
    }
  }
}
