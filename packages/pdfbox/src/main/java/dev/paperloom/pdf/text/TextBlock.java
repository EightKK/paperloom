package dev.paperloom.pdf.text;

import java.util.ArrayList;
import java.util.List;

/**
 * 枠の中に並べた文字。位置はすべて文字の枠の左上からの px。
 *
 * @param lines 行
 * @param heightPx 全部の行の高さ
 * @param maxLineWidthPx いちばん長い行の幅（はみ出しの判定に使う）
 * @param style 文字の見た目（縮小した後の大きさ）
 */
public record TextBlock(List<Line> lines, double heightPx, double maxLineWidthPx, TextStyle style) {

  /**
   * 1行。
   *
   * @param text 行の文字
   * @param topPx 行の上端
   * @param baselinePx ベースライン
   * @param xPx 行の左端
   * @param gapsPx 文字の後ろに足す間隔（均等割付。文字ごと）
   */
  public record Line(ShapedText text, double topPx, double baselinePx, double xPx, double[] gapsPx) {

    /** index 番目の文字の後ろに足す間隔。均等割付でない行では 0。 */
    public double gapPx(int index) {
      return gapsPx == null ? 0 : gapsPx[index];
    }
  }

  /**
   * 文字を並べる。
   *
   * @param boxWidthPx 文字の枠の幅
   * @param wrap 枠の幅で折り返すか（false なら改行文字だけで改行する）
   * @param align left・center・right・distribute
   */
  public static TextBlock layout(
      String text, TextStyle style, FontSession fonts, double boxWidthPx, boolean wrap, String align) {
    FontFace primary = fonts.face(style.fontKey(), style.bold());
    List<Line> lines = new ArrayList<>();
    double topPx = 0;
    double maxWidthPx = 0;
    for (String paragraph : LineBreaker.paragraphs(text)) {
      ShapedText shaped = ShapedText.shape(paragraph, style, fonts);
      List<ShapedText> wrapped = wrap ? LineBreaker.wrap(shaped, boxWidthPx) : List.of(shaped);
      for (int index = 0; index < wrapped.size(); index++) {
        ShapedText lineText = wrapped.get(index);
        LineMetrics metrics = LineMetrics.of(lineText, primary, style);
        // 折り返した行の末尾の空白は幅に数えない。段落の最後の行の空白は、書いたとおり幅に数える。
        boolean endsParagraph = index == wrapped.size() - 1;
        double widthPx = endsParagraph ? lineText.widthPx() : lineText.widthWithoutTrailingSpacesPx();
        maxWidthPx = Math.max(maxWidthPx, widthPx);
        double[] gaps = "distribute".equals(align) ? Justify.gaps(lineText, boxWidthPx - widthPx) : null;
        double xPx = gaps == null ? alignedX(align, boxWidthPx, widthPx) : 0;
        lines.add(new Line(lineText, topPx, topPx + metrics.baselinePx(), xPx, gaps));
        topPx += metrics.heightPx();
      }
    }
    return new TextBlock(lines, topPx, maxWidthPx, style);
  }

  /**
   * 縦書きの文字を並べる。行（列）は右から左へ並ぶ。結果の向きは横書きと入れ替わり、
   * Line の topPx は右端からの列の位置、xPx は上端からの位置、baselinePx は列の中心になる。
   * heightPx は全部の列の幅、maxLineWidthPx はいちばん長い列の長さ。
   *
   * @param boxHeightPx 文字の枠の高さ（列の長さ）
   * @param allUpright すべての文字を立てるか
   */
  public static TextBlock layoutVertical(
      String text,
      TextStyle style,
      FontSession fonts,
      double boxHeightPx,
      boolean wrap,
      String align,
      boolean allUpright) {
    List<Line> lines = new ArrayList<>();
    double columnPx = style.lineHeightPx();
    double centerPx = LineMetrics.centralBaselinePx(fonts.face(style.fontKey(), style.bold()), style);
    double rightPx = 0;
    double maxLengthPx = 0;
    for (String paragraph : LineBreaker.paragraphs(text)) {
      ShapedText shaped = ShapedText.shapeVertical(paragraph, style, fonts, allUpright);
      List<ShapedText> wrapped = wrap ? LineBreaker.wrap(shaped, boxHeightPx) : List.of(shaped);
      for (int index = 0; index < wrapped.size(); index++) {
        ShapedText column = wrapped.get(index);
        boolean endsParagraph = index == wrapped.size() - 1;
        double lengthPx = endsParagraph ? column.widthPx() : column.widthWithoutTrailingSpacesPx();
        maxLengthPx = Math.max(maxLengthPx, lengthPx);
        double[] gaps = "distribute".equals(align) ? Justify.gaps(column, boxHeightPx - lengthPx) : null;
        double startPx = gaps == null ? alignedX(align, boxHeightPx, lengthPx) : 0;
        lines.add(new Line(column, rightPx, rightPx + centerPx, startPx, gaps));
        rightPx += columnPx;
      }
    }
    return new TextBlock(lines, rightPx, maxLengthPx, style);
  }

  /** index 番目の行の高さ（次の行の上端まで。最後の行は全体の下端まで）。 */
  public double lineHeightPx(int index) {
    double bottomPx = index + 1 < lines.size() ? lines.get(index + 1).topPx() : heightPx;
    return bottomPx - lines.get(index).topPx();
  }

  /**
   * 行 [from, to) だけを取り出す。位置は from の行の上端を 0 にする
   * （1ページより高い表の行を、文字の行の境で分けて、続きを次のページに描くため）。
   */
  public TextBlock slice(int from, int to) {
    double basePx = lines.get(from).topPx();
    List<Line> moved = new ArrayList<>();
    for (Line line : lines.subList(from, to)) {
      moved.add(new Line(line.text(), line.topPx() - basePx, line.baselinePx() - basePx, line.xPx(), line.gapsPx()));
    }
    double bottomPx = to < lines.size() ? lines.get(to).topPx() : heightPx;
    return new TextBlock(moved, bottomPx - basePx, maxLineWidthPx, style);
  }

  /** いちばん長い行の幅（折り返さないとき。row の中で幅を決めない文字の幅に使う）。 */
  public static double maxContentWidthPx(String text, TextStyle style, FontSession fonts) {
    double max = 0;
    for (String paragraph : LineBreaker.paragraphs(text)) {
      max = Math.max(max, ShapedText.shape(paragraph, style, fonts).widthPx());
    }
    return max;
  }

  /** 横の揃え。枠より長い行は、揃えに関係なく左端から描く（はみ出しは右に出る）。 */
  private static double alignedX(String align, double boxWidthPx, double lineWidthPx) {
    double free = Math.max(boxWidthPx - lineWidthPx, 0);
    return switch (align) {
      case "right" -> free;
      case "center" -> LineMetrics.toLayoutUnit(free / 2);
      default -> 0;
    };
  }
}
