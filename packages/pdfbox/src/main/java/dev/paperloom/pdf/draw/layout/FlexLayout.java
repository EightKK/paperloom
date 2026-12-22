package dev.paperloom.pdf.draw.layout;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.table.FlowTable;
import dev.paperloom.pdf.draw.text.TextDrawer;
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
 *   <li>row の子の幅：widthMm は固定、weight は残りの幅を比率で分ける、どちらもなければ中身の幅（max-content。
 *       {@link MaxContentWidth}）
 *   <li>stack の子の幅：widthMm がなければ全幅
 *   <li>高さ：heightMm がなければ中身の高さ（row の stretch なら row の高さ）
 *   <li>表示の条件（when）を満たさない子は、場所も詰める
 * </ul>
 */
public final class FlexLayout {

  /**
   * 位置を決めた子。
   *
   * @param index 親の children の中の位置（表示の条件で描かない子も数える。部品の場所 /children/index に使う）
   */
  public record Placed(JsonObject component, int index, Rect rect) {}

  private FlexLayout() {}

  public static List<Placed> row(JsonObject row, Rect rect, DrawContext context) {
    List<JsonObject> all = row.objects("children");
    List<Integer> indexes = visibleIndexes(all, context);
    List<JsonObject> children = indexes.stream().map(all::get).toList();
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
      placed.add(new Placed(child, indexes.get(index), new Rect(x, rect.y() + offsetY, widths[index], height)));
      x += widths[index] + gap;
    }
    return placed;
  }

  public static List<Placed> stack(JsonObject stack, Rect rect, DrawContext context) {
    double gap = stack.number("gapMm", Defaults.GAP_MM);
    List<Placed> placed = new ArrayList<>();
    double y = rect.y();
    List<JsonObject> all = stack.objects("children");
    for (int index : visibleIndexes(all, context)) {
      JsonObject child = all.get(index);
      double width = child.number("widthMm", rect.width());
      double height = intrinsicHeight(child, width, context);
      placed.add(new Placed(child, index, new Rect(rect.x(), y, width, height)));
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
  public static FlowTable tableOf(JsonObject table, double widthMm, DrawContext context) {
    return new FlowTable(table, LineMetrics.mmToLayoutUnit(widthMm), context);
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
        widths[index] = MaxContentWidth.of(child, context);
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

  /** 表示の条件（when）を満たす子。満たさない子は場所も詰める。 */
  static List<JsonObject> visibleChildren(JsonObject container, DrawContext context) {
    List<JsonObject> all = container.objects("children");
    return visibleIndexes(all, context).stream().map(all::get).toList();
  }

  /** 表示の条件（when）を満たす子の、children の中の位置。 */
  private static List<Integer> visibleIndexes(List<JsonObject> children, DrawContext context) {
    List<Integer> visible = new ArrayList<>();
    for (int index = 0; index < children.size(); index++) {
      if (Conditions.isVisible(children.get(index), context.scope())) {
        visible.add(index);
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
