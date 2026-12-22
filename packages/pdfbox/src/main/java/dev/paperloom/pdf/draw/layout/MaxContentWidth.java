package dev.paperloom.pdf.draw.layout;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.text.TextDrawer;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.Units;
import java.util.List;

/** 部品の折り返さないときの幅（CSS の max-content の幅）を求める。row の子の幅に使う（{@link FlexLayout}）。 */
final class MaxContentWidth {

  /** 幅を決めない置き換え要素（区切り線の SVG）の幅（px）。CSS の置き換え要素の既定の幅。 */
  private static final double REPLACED_ELEMENT_DEFAULT_WIDTH_PX = 300;

  /**
   * 幅を割合（width: 100%）で決めた表の、中身の幅（px）。Chrome は表の幅の上限（Blink の kTableMaxWidth）として数える
   * （Chrome で測った値）。
   */
  private static final double TABLE_MAX_WIDTH_PX = 1_000_000;

  private MaxContentWidth() {}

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
  static double of(JsonObject component, DrawContext context) {
    if (component.has("widthMm")) {
      return component.number("widthMm");
    }
    return switch (component.string("type")) {
      case "text" -> TextDrawer.maxContentWidthMm(component, context);
      case "stack" -> {
        double widest = 0;
        for (JsonObject child : FlexLayout.visibleChildren(component, context)) {
          widest = Math.max(widest, of(child, context));
        }
        yield widest;
      }
      case "row" -> {
        List<JsonObject> children = FlexLayout.visibleChildren(component, context);
        double total = component.number("gapMm", Defaults.GAP_MM) * Math.max(children.size() - 1, 0);
        for (JsonObject child : children) {
          total += of(child, context);
        }
        yield total;
      }
      case "rule" -> Units.pxToMm(REPLACED_ELEMENT_DEFAULT_WIDTH_PX);
      case "table" -> Units.pxToMm(TABLE_MAX_WIDTH_PX);
      default -> 0;
    };
  }
}
