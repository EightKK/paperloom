package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.ScalarValues;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 大きさの決まった帳票（single・fixedRows・labelSheet）で、部品が描ける領域（ラベル用紙では1面）からはみ出していないかを
 * 確かめ、render.page_overflow（エラー）で知らせる。本体は描ける領域で切って描くので、はみ出した部分は印刷物から黙って
 * 欠ける（1件1枚の発行で、ロット番号などが消える）。ブラウザの診断（vue の diagnostics/page-overflow.ts）と同じ部品を、
 * 同じ文で知らせる。
 *
 * <ul>
 *   <li>確かめるのは、位置と大きさを決めて描く部品（{@link ComponentDrawer#draw} と固定行数の表）の枠。line は確かめない
 *       （座標は検証で box と比べてあり、box と一緒に確かめる。ブラウザも同じ）
 *   <li>はみ出した部品の中に、はみ出した部品があれば、いちばん内側の部品だけを知らせる（直す部品を指すため）
 * </ul>
 *
 * <p>1ページ（ラベル用紙では1面）の body を描く間だけ使う。描き終えてから {@link #report} で知らせる。
 */
public final class PageBounds {

  /**
   * はみ出しとして扱わない幅（mm）。Java の位置は丸めないが、ブラウザ（位置と大きさを 1/64px 単位に丸めて計る）と
   * 同じ部品を知らせるため、ブラウザの診断（page-overflow.ts の TOLERANCE_MM）と同じ値にする。
   */
  static final double TOLERANCE_MM = 0.1;

  /** はみ出した辺の名前。excess の並び（上・下・左・右）と同じ順。 */
  private static final String[] SIDE_NAMES = {"上", "下", "左", "右"};

  private final Rect area;
  private final Rect visible;
  private final boolean isLabel;
  /** はみ出した部品の場所と、診断文。描いた順。 */
  private final Map<String, String> overflows = new LinkedHashMap<>();

  /**
   * @param area 描ける領域（ラベル用紙では1面）。用紙の左上からの位置
   * @param isLabel ラベル用紙の1面か（文で「ラベル1面」と書く）
   */
  public PageBounds(Rect area, boolean isLabel) {
    this(area, isLabel, area);
  }

  /** 補正後に用紙の端で欠ける部分を除く。部品の配置とクリップには元の area を使う。 */
  public PageBounds(Rect area, boolean isLabel, Rect paper) {
    double left = Math.max(area.x(), paper.x());
    double top = Math.max(area.y(), paper.y());
    this.visible = new Rect(left, top, Math.min(area.right(), paper.right()) - left,
        Math.min(area.bottom(), paper.bottom()) - top);
    this.area = area;
    this.isLabel = isLabel;
  }

  /** 描ける領域（ラベル用紙では1面）。 */
  public Rect area() {
    return area;
  }

  /** 部品の枠を確かめ、はみ出していれば覚える。同じ部品の枠は、最初のものだけを覚える。 */
  void check(String path, Rect rect) {
    // 元の配置に問題があれば、補正値を変えても直らない。
    if (!checkLimit(path, rect, area, false)) {
      checkLimit(path, rect, visible, true);
    }
  }

  private boolean checkLimit(String path, Rect rect, Rect limit, boolean offset) {
    double[] excess = {
      limit.y() - rect.y(), rect.bottom() - limit.bottom(), limit.x() - rect.x(), rect.right() - limit.right()
    };
    for (double value : excess) {
      if (value > TOLERANCE_MM) {
        overflows.putIfAbsent(path, message(excess, offset));
        return true;
      }
    }
    return false;
  }

  /** 覚えたはみ出しのうち、中にはみ出した部品を持たない部品を知らせる。 */
  public void report(DrawContext context) {
    for (Map.Entry<String, String> overflow : overflows.entrySet()) {
      String inside = overflow.getKey() + "/";
      if (overflows.keySet().stream().noneMatch(path -> path.startsWith(inside))) {
        context.report(Issue.error("render.page_overflow", overflow.getKey(), overflow.getValue()));
      }
    }
  }

  /** ブラウザの診断と同じ文。長さは 0.1mm 単位に丸める。 */
  private String message(double[] excess, boolean offset) {
    List<String> sides = new ArrayList<>();
    for (int index = 0; index < excess.length; index++) {
      if (excess[index] > TOLERANCE_MM) {
        sides.add(SIDE_NAMES[index] + "に約 " + ScalarValues.toJsString(Math.round(excess[index] * 10) / 10.0) + "mm");
      }
    }
    if (offset) {
      return "印字位置補正により用紙の" + String.join("・", sides) + " はみ出しています。補正値を確認してください";
    }
    String name = isLabel ? "ラベル1面" : "用紙の描ける領域";
    return name + "から、" + String.join("・", sides) + " はみ出しています。はみ出した部分は印刷されません";
  }
}
