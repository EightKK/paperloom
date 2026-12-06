package dev.paperloom.pdf.text;

import java.util.function.Function;

/**
 * 文字を枠に収める大きさを探す（fit: shrink）。
 * 0.25pt 刻みの二分探索で、収まる最大の大きさを求める。
 */
public final class TextFitter {

  /** 縮小するときの刻み（pt）。 */
  private static final double STEP_PT = 0.25;
  /** はみ出しの判定の許容（px）。 */
  private static final double TOLERANCE_PX = 1;

  private TextFitter() {}

  /**
   * 1行のまま（改行文字だけで改行して）枠に収まる最大の大きさで並べる。
   * 下限まで小さくしても収まらないときは、下限の大きさで並べる。
   */
  public static TextBlock shrink(
      String text,
      TextStyle style,
      double minPt,
      FontSession fonts,
      double widthPx,
      double heightPx,
      String align) {
    return shrink(
        size -> TextBlock.layout(text, size, fonts, widthPx, false, align), style, minPt, widthPx, heightPx);
  }

  /**
   * 並べ方（layout）を渡して縮める。縦書きでは、行の長さを枠の高さ、行の並びを枠の幅と比べるよう
   * widthPx・heightPx を入れ替えて渡す。
   */
  public static TextBlock shrink(
      Function<TextStyle, TextBlock> layout, TextStyle style, double minPt, double widthPx, double heightPx) {
    double maxPt = style.sizePt();
    double lowerPt = Math.min(minPt, maxPt);
    TextBlock largest = layout.apply(style);
    if (fits(largest, widthPx, heightPx)) {
      return largest;
    }
    TextBlock smallest = layout.apply(style.withSize(lowerPt));
    if (!fits(smallest, widthPx, heightPx)) {
      return smallest;
    }
    int low = 0;
    int high = (int) Math.floor((maxPt - lowerPt) / STEP_PT);
    TextBlock best = smallest;
    while (high - low > 1) {
      int middle = (low + high) / 2;
      TextBlock candidate = layout.apply(style.withSize(lowerPt + middle * STEP_PT));
      if (fits(candidate, widthPx, heightPx)) {
        low = middle;
        best = candidate;
      } else {
        high = middle;
      }
    }
    return best;
  }

  /** 幅と高さを整数の px に丸めて比べる。 */
  public static boolean fits(TextBlock block, double widthPx, double heightPx) {
    return Math.round(block.maxLineWidthPx()) <= Math.round(widthPx) + TOLERANCE_PX
        && Math.round(block.heightPx()) <= Math.round(heightPx) + TOLERANCE_PX;
  }
}
