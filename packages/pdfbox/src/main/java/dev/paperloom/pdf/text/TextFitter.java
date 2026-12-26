package dev.paperloom.pdf.text;

import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 文字を枠に収める大きさを探す（fit: shrink）。
 * 0.25pt 刻みの二分探索で、収まる最大の大きさを求める。
 */
public final class TextFitter {

  /** 縮小するときの刻み（pt）。 */
  private static final double STEP_PT = 0.25;
  /** はみ出しの判定の許容（px）。 */
  private static final double TOLERANCE_PX = 1;
  /**
   * 1行のまま縮める文字（shrink）の、行の長さの許容（px）。はみ出しの判定と同じ 1px を許すと、最後の文字の端が枠で
   * 切れる。計算の誤差の分だけを許す（ブラウザの measure-overflow.ts と同じ値）。
   */
  private static final double LINE_TOLERANCE_PX = 0.05;

  private TextFitter() {}

  /** 文字の見た目（大きさ）と、枠の幅で折り返すかから、文字を並べる関数。横書きと縦書きで並べ方が違う。 */
  @FunctionalInterface
  public interface Layout {
    TextBlock layout(TextStyle style, boolean wrap);
  }

  /**
   * fit の指定で並べる。shrink は1行のまま（改行文字だけで改行して）、wrapShrink は折り返したうえで、枠に収まる
   * 最大の大きさまで縮める。clip は折り返さず、それ以外（wrap）は折り返す。縦書きでは、行の長さを枠の高さ、
   * 行の並びを枠の幅と比べるよう widthPx・heightPx を入れ替えて渡す。
   *
   * @param widthPx 行の長さと比べる枠の長さ
   * @param heightPx 行の並びと比べる枠の長さ
   */
  public static TextBlock fit(String fit, Layout layout, TextStyle style, double minPt, double widthPx, double heightPx) {
    return switch (fit) {
      case "shrink" -> shrink(size -> layout.layout(size, false), style, minPt, block -> fitsOnLine(block, widthPx, heightPx));
      case "wrapShrink" -> shrink(size -> layout.layout(size, true), style, minPt, block -> fits(block, widthPx, heightPx));
      case "clip" -> layout.layout(style, false);
      default -> layout.layout(style, true);
    };
  }

  /**
   * 並べ方（layout）を渡して、枠に収まる最大の大きさまで縮める。下限まで小さくしても収まらないときは、
   * 下限の大きさで並べる。
   */
  public static TextBlock shrink(
      Function<TextStyle, TextBlock> layout, TextStyle style, double minPt, Predicate<TextBlock> fits) {
    double maxPt = style.sizePt();
    double lowerPt = Math.min(minPt, maxPt);
    TextBlock largest = layout.apply(style);
    if (fits.test(largest)) {
      return largest;
    }
    TextBlock smallest = layout.apply(style.withSize(lowerPt));
    if (!fits.test(smallest)) {
      return smallest;
    }
    int low = 0;
    // 収まらないことが分かっている刻み。切り捨てると、まだ試していない最後の刻み（元の大きさのすぐ下）を
    // 収まらないものとして扱い、1段小さい大きさを返してしまう。
    int high = (int) Math.ceil((maxPt - lowerPt) / STEP_PT);
    TextBlock best = smallest;
    while (high - low > 1) {
      int middle = (low + high) / 2;
      TextBlock candidate = layout.apply(style.withSize(lowerPt + middle * STEP_PT));
      if (fits.test(candidate)) {
        low = middle;
        best = candidate;
      } else {
        high = middle;
      }
    }
    return best;
  }

  /** 1行のままの文字が枠に収まるか。行の長さは、文字の端が切れないよう丸めずに比べる。 */
  static boolean fitsOnLine(TextBlock block, double widthPx, double heightPx) {
    return block.maxLineWidthPx() <= widthPx + LINE_TOLERANCE_PX && excessPx(block.heightPx(), heightPx) == 0;
  }

  /** 幅と高さを整数の px に丸めて比べる。 */
  public static boolean fits(TextBlock block, double widthPx, double heightPx) {
    return excessPx(block.maxLineWidthPx(), widthPx) == 0 && excessPx(block.heightPx(), heightPx) == 0;
  }

  /** 中身が枠からはみ出した長さ（px）。整数の px に丸めて比べ、許容の範囲なら 0。 */
  public static double excessPx(double contentPx, double boxPx) {
    return Math.round(contentPx) <= Math.round(boxPx) + TOLERANCE_PX ? 0 : contentPx - boxPx;
  }
}
