package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.Conditions;
import java.util.ArrayList;
import java.util.List;

/**
 * stack（上から順に並べる）と row（左から順に並べる）の子の位置を決める。
 *
 * <ul>
 *   <li>row の子の幅：widthMm は固定、weight は残りの幅を比率で分ける、どちらもなければ中身の幅（max-content）
 *   <li>stack の子の幅：widthMm がなければ全幅
 *   <li>高さ：heightMm がなければ中身の高さ（row の stretch なら row の高さ）
 *   <li>表示の条件（when）を満たさない子は、場所も詰める
 * </ul>
 */
final class FlexLayout {

  /** 位置を決めた子。 */
  record Placed(JsonObject component, Rect rect) {}

  /** 幅を決めない置き換え要素（区切り線の SVG）の幅（px）。CSS の置き換え要素の既定の幅。 */
  private static final double REPLACED_ELEMENT_DEFAULT_WIDTH_PX = 300;

  /**
   * 幅を割合（width: 100%）で決めた表の、中身の幅（px）。Chrome は表の幅の上限（Blink の kTableMaxWidth）として数える
   * （Chrome で測った値）。
   */
  private static final double TABLE_MAX_WIDTH_PX = 1_000_000;

  private FlexLayout() {}

  static List<Placed> row(JsonObject row, Rect rect, DrawContext context) {
    List<JsonObject> children = visibleChildren(row, context);
    double gap = row.number("gapMm", Defaults.GAP_MM);
    double[] widths = rowWidths(children, rect.width() - gap * Math.max(children.size() - 1, 0), context);
    String align = row.string("verticalAlign", Defaults.VERTICAL_ALIGN);
    double[] heights = new double[children.size()];
    for (int index = 0; index < children.size(); index++) {
      heights[index] = intrinsicHeight(children.get(index), widths[index], context);
    }
    double rowHeight = Double.isNaN(rect.height()) ? max(heights) : rect.height();
    List<Placed> placed = new ArrayList<>();
    double x = rect.x();
    for (int index = 0; index < children.size(); index++) {
      JsonObject child = children.get(index);
      double height = heights[index];
      if ("stretch".equals(align) && !child.has("heightMm")) {
        height = rowHeight;
      }
      double offsetY =
          switch (align) {
            case "middle" -> (rowHeight - height) / 2;
            case "bottom" -> rowHeight - height;
            default -> 0;
          };
      placed.add(new Placed(child, new Rect(x, rect.y() + offsetY, widths[index], height)));
      x += widths[index] + gap;
    }
    return placed;
  }

  static List<Placed> stack(JsonObject stack, Rect rect, DrawContext context) {
    double gap = stack.number("gapMm", Defaults.GAP_MM);
    List<Placed> placed = new ArrayList<>();
    double y = rect.y();
    for (JsonObject child : visibleChildren(stack, context)) {
      double width = child.number("widthMm", rect.width());
      double height = intrinsicHeight(child, width, context);
      placed.add(new Placed(child, new Rect(rect.x(), y, width, height)));
      y += height + gap;
    }
    return placed;
  }

  /** 幅を決めたときの部品の高さ（mm）。heightMm があればそれを使う。 */
  static double intrinsicHeight(JsonObject component, double widthMm, DrawContext context) {
    if (component.has("heightMm")) {
      return component.number("heightMm");
    }
    return switch (component.string("type")) {
      case "text" -> TextDrawer.contentHeightMm(component, widthMm, context);
      case "rule" -> component.number("thicknessMm", Defaults.LINE_MM);
      case "row" -> {
        double[] heights =
            row(component, new Rect(0, 0, widthMm, Double.NaN), context).stream()
                .mapToDouble(placed -> placed.rect().height())
                .toArray();
        yield max(heights);
      }
      case "stack" -> {
        List<Placed> placed = stack(component, new Rect(0, 0, widthMm, Double.NaN), context);
        yield placed.isEmpty() ? 0 : placed.get(placed.size() - 1).rect().bottom();
      }
      case "table" -> Units.pxToMm(tableOf(component, widthMm, context).totalHeightPx());
      default -> 0;
    };
  }

  /**
   * row の中の stack に置いた表。本体の stack に置いた表と同じ規則で並べ、途中で改ページせずに描く
   * （row は途中で分けない部品なので、Web の印刷でも行の途中で分かれない）。
   */
  static FlowTable tableOf(JsonObject table, double widthMm, DrawContext context) {
    return new FlowTable(table, LineMetrics.toLayoutUnit(Units.mmToPx(widthMm)), context);
  }

  /** row の子の幅。flex の伸び縮みの規則（flex-grow・flex-shrink）で決める。 */
  private static double[] rowWidths(List<JsonObject> children, double available, DrawContext context) {
    int count = children.size();
    double[] widths = new double[count];
    double[] grow = new double[count];
    boolean[] shrinkable = new boolean[count];
    for (int index = 0; index < count; index++) {
      JsonObject child = children.get(index);
      if (child.has("widthMm")) {
        widths[index] = child.number("widthMm");
      } else if (child.has("weight")) {
        grow[index] = child.number("weight");
        shrinkable[index] = true;
      } else {
        widths[index] = maxContentWidth(child, context);
        shrinkable[index] = true;
      }
    }
    double free = available - sum(widths);
    double totalGrow = sum(grow);
    if (free > 0 && totalGrow > 0) {
      for (int index = 0; index < count; index++) {
        widths[index] += free * grow[index] / totalGrow;
      }
    } else if (free < 0) {
      double shrinkBase = 0;
      for (int index = 0; index < count; index++) {
        shrinkBase += shrinkable[index] ? widths[index] : 0;
      }
      for (int index = 0; index < count && shrinkBase > 0; index++) {
        if (shrinkable[index]) {
          widths[index] = Math.max(widths[index] + free * widths[index] / shrinkBase, 0);
        }
      }
    }
    return widths;
  }

  /**
   * 折り返さないときの幅（mm。CSS の max-content の幅）。row の中で幅も weight もない子は、画面（flex: 0 1 auto）で
   * この幅になる。widthMm があればそれを使い、なければ Chrome が paperloom.css の stack・row を組むときと同じく求める。
   *
   * <ul>
   *   <li>stack（縦並びの flex）：表示する子の幅の最大
   *   <li>row（横並びの flex）：表示する子の幅と間隔の和。weight の子も中身の幅で数える（Chrome は中身の幅の計算に
   *       flex-basis 0 を使わない）
   *   <li>box：子は位置を決めて置く（position: absolute）ので幅にならず 0
   *   <li>rule（SVG）：幅を決めないと置き換え要素の既定の幅（300px）
   *   <li>table（width: 100%）：Chrome は表の幅の上限（1,000,000px）として数える
   * </ul>
   */
  static double maxContentWidth(JsonObject component, DrawContext context) {
    if (component.has("widthMm")) {
      return component.number("widthMm");
    }
    return switch (component.string("type")) {
      case "text" -> TextDrawer.maxContentWidthMm(component, context);
      case "stack" -> {
        double widest = 0;
        for (JsonObject child : visibleChildren(component, context)) {
          widest = Math.max(widest, maxContentWidth(child, context));
        }
        yield widest;
      }
      case "row" -> {
        List<JsonObject> children = visibleChildren(component, context);
        double total = component.number("gapMm", Defaults.GAP_MM) * Math.max(children.size() - 1, 0);
        for (JsonObject child : children) {
          total += maxContentWidth(child, context);
        }
        yield total;
      }
      case "rule" -> Units.pxToMm(REPLACED_ELEMENT_DEFAULT_WIDTH_PX);
      case "table" -> Units.pxToMm(TABLE_MAX_WIDTH_PX);
      default -> 0;
    };
  }

  private static List<JsonObject> visibleChildren(JsonObject container, DrawContext context) {
    List<JsonObject> visible = new ArrayList<>();
    for (JsonObject child : container.objects("children")) {
      if (Conditions.isVisible(child, context.scope())) {
        visible.add(child);
      }
    }
    return visible;
  }

  private static double sum(double[] values) {
    double total = 0;
    for (double value : values) {
      total += value;
    }
    return total;
  }

  private static double max(double[] values) {
    double result = 0;
    for (double value : values) {
      result = Math.max(result, value);
    }
    return result;
  }
}
