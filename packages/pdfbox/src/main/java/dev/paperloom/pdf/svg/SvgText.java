package dev.paperloom.pdf.svg;

import dev.paperloom.pdf.text.FontFace;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.text.ShapedText;
import dev.paperloom.pdf.text.TextStyle;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * SVG の文字（text・tspan）を帳票の書体で描く。font-family に Mincho・明朝・serif があれば明朝、Maru があれば
 * 丸ゴシック、ほかはゴシックにする。書体がない（fonts が null）ときは描かない。
 */
final class SvgText {

  /** SVG の px を PDF の pt にする比（96px が 72pt）。 */
  private static final double PT_PER_PX = 0.75;
  /** 文字の行の高さ（文字の大きさに対する比。1行だけを描くので、字形を選ぶためだけに使う）。 */
  private static final double LINE_HEIGHT = 1.2;

  private final FontSession fonts;
  private final SvgStyleSheet styleSheet;
  private final SvgDrawBudget budget;

  SvgText(FontSession fonts, SvgStyleSheet styleSheet, SvgDrawBudget budget) {
    this.fonts = fonts;
    this.styleSheet = styleSheet;
    this.budget = budget;
  }

  /** text 要素。x・y から書き始め、tspan の位置の指定で書く位置を動かす。 */
  void draw(Element element, SvgStyle style, PDPageContentStream out) throws IOException {
    double[] position = {first(element, "x", 0), first(element, "y", 0)};
    run(element, style, position, out);
  }

  private void run(Element element, SvgStyle style, double[] position, PDPageContentStream out) throws IOException {
    NodeList nodes = element.getChildNodes();
    for (int index = 0; index < nodes.getLength(); index++) {
      Node node = nodes.item(index);
      if (node.getNodeType() == Node.TEXT_NODE) {
        String text = node.getTextContent().replaceAll("\\s+", " ");
        if (!text.isBlank()) {
          position[0] = line(text, style, position[0], position[1], out);
        }
      } else if (node instanceof Element child && SvgElements.tag(child).equals("tspan")) {
        SvgStyle childStyle = SvgStyle.of(child, style, styleSheet.declarationsOf(child));
        if (child.hasAttribute("x")) {
          position[0] = first(child, "x", position[0]);
        }
        if (child.hasAttribute("y")) {
          position[1] = first(child, "y", position[1]);
        }
        position[0] += first(child, "dx", 0);
        position[1] += first(child, "dy", 0);
        run(child, childStyle, position, out);
      }
    }
  }

  /** 1行の文字を描き、次の文字の位置（x）を返す。 */
  private double line(String text, SvgStyle style, double x, double y, PDPageContentStream out) throws IOException {
    budget.count(text.length());
    if (!style.visible || style.fill.color() == null || fonts == null || !SvgGeometry.isUsable(x) || !SvgGeometry.isUsable(y)) {
      return x;
    }
    TextStyle textStyle = new TextStyle(fontKeyOf(style.fontFamily), style.bold, style.fontSize * PT_PER_PX, LINE_HEIGHT, 0);
    ShapedText shaped = ShapedText.shape(text, textStyle, fonts);
    double width = shaped.widthPx();
    double start =
        switch (style.textAnchor) {
          case "middle" -> x - width / 2;
          case "end" -> x - width;
          default -> x;
        };
    if (!SvgGeometry.isUsable(start) || !SvgGeometry.isUsable(start + width)) {
      return x;
    }
    out.saveGraphicsState();
    SvgColor color = style.fill.color();
    SvgPainter.alpha(style.opacity * style.fillOpacity * color.alpha(), out);
    out.setNonStrokingColor(color.red(), color.green(), color.blue());
    double cursor = start;
    List<ShapedText.Glyph> glyphs = shaped.glyphs();
    int from = 0;
    while (from < glyphs.size()) {
      FontFace face = glyphs.get(from).face();
      int to = from + 1;
      while (to < glyphs.size() && glyphs.get(to).face() == face) {
        to++;
      }
      StringBuilder run = new StringBuilder();
      double runWidth = 0;
      for (int index = from; index < to; index++) {
        run.append(glyphs.get(index).text());
        runWidth += glyphs.get(index).advancePx();
      }
      if (face.hasGlyph(glyphs.get(from).codePoint()) && !run.toString().isBlank()) {
        out.beginText();
        out.setFont(face.pdfFont(), (float) style.fontSize);
        out.setTextMatrix(SvgGeometry.matrix(1, 0, 0, -1, cursor, y));
        out.showText(run.toString());
        out.endText();
      }
      cursor += runWidth;
      from = to;
    }
    out.restoreGraphicsState();
    return start + width;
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

  /** 位置の属性（x・y・dx・dy）の最初の数。文字ごとの位置の並びは扱わない。 */
  private static double first(Element element, String name, double fallback) {
    double[] values = SvgGeometry.numbers(element.getAttribute(name));
    return values.length > 0 ? values[0] : fallback;
  }
}
