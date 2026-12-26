package dev.paperloom.pdf.svg;

import dev.paperloom.pdf.text.FontFace;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.text.ShapedText;
import dev.paperloom.pdf.text.TextStyle;
import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.w3c.dom.Element;

/**
 * SVG の文字（text・tspan）を帳票の書体で描く。font-family に Mincho・明朝・serif があれば明朝、Maru があれば
 * 丸ゴシック、ほかはゴシックにする。書体がない（fonts が null）ときは描かない。
 */
final class SvgText {

  /** SVG の px を PDF の pt にする比（96px が 72pt）。 */
  private static final double PT_PER_PX = 0.75;
  /** 文字の行の高さ（文字の大きさに対する比。1行だけを描くので、字形を選ぶためだけに使う）。 */
  private static final double LINE_HEIGHT = 1.2;

  /** 文字を書く処理。 */
  @FunctionalInterface
  interface GlyphWriter {
    void write(PDPageContentStream out) throws IOException;
  }

  /** 位置の決まった文字と、その字形の並び。 */
  private record Line(SvgTextLayout.Run run, ShapedText text) implements GlyphWriter {

    /** 位置が PDF の数に収まるか。 */
    boolean isUsable() {
      return !text.isEmpty()
          && SvgGeometry.isUsable(run.x())
          && SvgGeometry.isUsable(run.x() + text.widthPx())
          && SvgGeometry.isUsable(run.y());
    }

    /** 描く文字が1つでもあるか。ない文字で切り抜くと、切り抜かれずにグラデーションが全面に出る。 */
    boolean hasDrawable() {
      return text.glyphs().stream().anyMatch(glyph -> glyph.isDrawable() && !glyph.text().isBlank());
    }

    /** 書体が変わるところと、描かない文字（書体にない文字など）のところで区切って書く。 */
    @Override
    public void write(PDPageContentStream out) throws IOException {
      List<ShapedText.Glyph> glyphs = text.glyphs();
      double cursor = run.x();
      int from = 0;
      while (from < glyphs.size()) {
        ShapedText.Glyph first = glyphs.get(from);
        StringBuilder part = new StringBuilder();
        double width = 0;
        int to = from;
        while (to < glyphs.size() && glyphs.get(to).face() == first.face() && glyphs.get(to).isDrawable() == first.isDrawable()) {
          part.append(glyphs.get(to).text());
          width += glyphs.get(to).advancePx();
          to++;
        }
        if (first.isDrawable() && !part.toString().isBlank()) {
          out.setFont(first.face().pdfFont(), (float) run.style().fontSize);
          out.setTextMatrix(SvgGeometry.matrix(1, 0, 0, -1, cursor, run.y()));
          out.showText(part.toString());
        }
        cursor += width;
        from = to;
      }
    }
  }

  private final FontSession fonts;
  private final SvgStyleSheet styleSheet;
  private final SvgPainter painter;
  private final SvgDrawBudget budget;
  private final Set<String> missingCharacters;

  SvgText(FontSession fonts, SvgStyleSheet styleSheet, SvgPainter painter, SvgDrawBudget budget, Set<String> missingCharacters) {
    this.fonts = fonts;
    this.styleSheet = styleSheet;
    this.painter = painter;
    this.budget = budget;
    this.missingCharacters = missingCharacters;
  }

  /** text 要素を描く。tspan の見た目と位置は {@link SvgTextLayout} が決める。 */
  void draw(Element element, SvgStyle style, PDPageContentStream out) throws IOException {
    if (fonts == null) {
      return;
    }
    List<Line> lines = new ArrayList<>();
    for (SvgTextLayout.Run run : SvgTextLayout.of(element, style, styleSheet, (text, textStyle) -> shape(text, textStyle).widthPx())) {
      budget.count(run.text().length());
      Line line = new Line(run, shape(run.text(), run.style()));
      if (line.isUsable()) {
        lines.add(line);
      }
    }
    double[] box = boxOf(lines);
    for (Line line : lines) {
      if (!line.run().style().visible) {
        continue;
      }
      missingCharacters.addAll(line.text().missingCharacters());
      if (line.hasDrawable()) {
        painter.text(line.run().style(), box, line, out);
      }
    }
  }

  /** 文字全体の囲み [x, y, 幅, 高さ]。縦は、行ごとの先頭の書体の、ベースラインから上の高さと下の深さで決める。 */
  private static double[] boxOf(List<Line> lines) {
    Rectangle2D box = null;
    for (Line line : lines) {
      FontFace face = line.text().glyphs().get(0).face();
      double size = line.run().style().fontSize;
      double top = line.run().y() - face.ascentEm() * size;
      double height = (face.ascentEm() + face.descentEm()) * size;
      Rectangle2D lineBox = new Rectangle2D.Double(line.run().x(), top, line.text().widthPx(), height);
      box = box == null ? lineBox : box.createUnion(lineBox);
    }
    return box == null ? new double[4] : new double[] {box.getX(), box.getY(), box.getWidth(), box.getHeight()};
  }

  private ShapedText shape(String text, SvgStyle style) {
    TextStyle textStyle = new TextStyle(fontKeyOf(style.fontFamily), style.bold, style.fontSize * PT_PER_PX, LINE_HEIGHT, 0);
    return ShapedText.shape(text, textStyle, fonts);
  }

  /** font-family から帳票の書体のキーを選ぶ。 */
  private static String fontKeyOf(String family) {
    String text = family.toLowerCase(Locale.ROOT);
    if (text.contains("maru") || text.contains("rounded") || text.contains("丸")) {
      return "rounded";
    }
    if (text.contains("mincho") || text.contains("明朝") || (text.contains("serif") && !text.contains("sans"))) {
      return "mincho";
    }
    return "gothic";
  }
}
