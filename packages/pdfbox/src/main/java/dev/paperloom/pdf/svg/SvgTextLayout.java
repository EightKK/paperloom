package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleBiFunction;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * SVG の文字（text と、その中の tspan）を、同じ見た目で続く文字ごとに分け、描く位置を決める。
 *
 * <p>位置は、x・y の指定から次の x・y の指定までのかたまりごとに決める。text-anchor（中央・右揃え）はかたまり全体の幅に
 * 当てるので、全部の文字を集めて空白を詰めてから計算する（tspan ごとに揃えると、途中で色を変えた文字が重なる）。
 */
final class SvgTextLayout {

  /** 描く文字。位置はベースラインの左端。 */
  record Run(String text, SvgStyle style, double x, double y) {}

  /** 位置の指定（x・y・dx・dy）。x・y の指定がなければ NaN。次に来る文字に当てる。 */
  private record Shift(double x, double y, double dx, double dy) {

    static final Shift NONE = new Shift(Double.NaN, Double.NaN, 0, 0);

    boolean startsChunk() {
      return !Double.isNaN(x) || !Double.isNaN(y);
    }
  }

  /** 位置を決める前の文字。 */
  private record Piece(StringBuilder text, SvgStyle style, Shift shift) {}

  private final SvgStyleSheet styleSheet;
  private final ToDoubleBiFunction<String, SvgStyle> widthOf;
  private final List<Piece> pieces = new ArrayList<>();
  /** まだ文字に当てていない位置の指定。 */
  private Shift pending;

  private SvgTextLayout(SvgStyleSheet styleSheet, ToDoubleBiFunction<String, SvgStyle> widthOf) {
    this.styleSheet = styleSheet;
    this.widthOf = widthOf;
  }

  /**
   * text 要素の文字を並べる。
   *
   * @param widthOf 文字の並びの幅を測る関数
   */
  static List<Run> of(
      Element text, SvgStyle style, SvgStyleSheet styleSheet, ToDoubleBiFunction<String, SvgStyle> widthOf) {
    SvgTextLayout layout = new SvgTextLayout(styleSheet, widthOf);
    layout.pending = shiftOf(text, style, new Shift(0, 0, 0, 0));
    layout.collect(text, style);
    layout.trimEnd();
    return layout.place();
  }

  // ---- 文字を集める ----

  private void collect(Element element, SvgStyle style) {
    NodeList nodes = element.getChildNodes();
    for (int index = 0; index < nodes.getLength(); index++) {
      Node node = nodes.item(index);
      if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE) {
        append(node.getNodeValue(), style);
      } else if (node instanceof Element child && SvgElements.tag(child).equals("tspan")) {
        collectSpan(child, style);
      }
    }
  }

  private void collectSpan(Element span, SvgStyle parentStyle) {
    SvgStyle style = SvgStyle.of(span, parentStyle, styleSheet.declarationsOf(span));
    if (style.displayNone) {
      return;
    }
    Shift outer = pending;
    int before = pieces.size();
    pending = shiftOf(span, style, outer);
    collect(span, style);
    if (pieces.size() == before) {
      // 位置の指定は tspan の中の文字に当てるので、文字のない tspan の指定は捨てる。
      pending = outer;
    }
  }

  /** 要素の位置の指定。書かれていないものは、外側の要素の指定のまま。 */
  private static Shift shiftOf(Element element, SvgStyle style, Shift outer) {
    return new Shift(
        position(element, "x", style, style.viewportWidth(), outer.x()),
        position(element, "y", style, style.viewportHeight(), outer.y()),
        position(element, "dx", style, style.viewportWidth(), outer.dx()),
        position(element, "dy", style, style.viewportHeight(), outer.dy()));
  }

  /** 位置の属性（x・y・dx・dy）の最初の長さ。文字ごとの位置の並びは扱わない。 */
  private static double position(Element element, String name, SvgStyle style, double percentBase, double fallback) {
    String first = element.getAttribute(name).trim().split("[\\s,]", 2)[0];
    return SvgValues.fontRelativeLength(first, style.fontSize, fallback, percentBase);
  }

  /** 文字を足す。続く空白は、要素の境をまたいでも1つに詰め、先頭の空白は除く（SVG の既定の空白の扱い）。 */
  private void append(String text, SvgStyle style) {
    for (int index = 0; index < text.length(); index++) {
      char letter = text.charAt(index);
      boolean space = letter == ' ' || letter == '\t' || letter == '\n' || letter == '\r';
      if (space && (pieces.isEmpty() || endsWithSpace())) {
        continue;
      }
      if (pieces.isEmpty() || last().style() != style || pending != Shift.NONE) {
        pieces.add(new Piece(new StringBuilder(), style, pending));
        pending = Shift.NONE;
      }
      last().text().append(space ? ' ' : letter);
    }
  }

  private Piece last() {
    return pieces.get(pieces.size() - 1);
  }

  private boolean endsWithSpace() {
    StringBuilder text = last().text();
    return text.charAt(text.length() - 1) == ' ';
  }

  private void trimEnd() {
    if (!pieces.isEmpty() && endsWithSpace()) {
      StringBuilder text = last().text();
      text.setLength(text.length() - 1);
    }
  }

  // ---- 位置を決める ----

  private List<Run> place() {
    List<Run> runs = new ArrayList<>();
    double x = 0;
    double y = 0;
    int start = 0;
    while (start < pieces.size()) {
      int end = start + 1;
      while (end < pieces.size() && !pieces.get(end).shift().startsChunk()) {
        end++;
      }
      Shift first = pieces.get(start).shift();
      x = Double.isNaN(first.x()) ? x : first.x();
      y = Double.isNaN(first.y()) ? y : first.y();
      List<Run> chunk = new ArrayList<>();
      double cursor = x;
      for (Piece piece : pieces.subList(start, end)) {
        cursor += piece.shift().dx();
        y += piece.shift().dy();
        chunk.add(new Run(piece.text().toString(), piece.style(), cursor, y));
        cursor += widthOf.applyAsDouble(piece.text().toString(), piece.style());
      }
      double move = anchorShift(pieces.get(start).style().textAnchor, cursor - chunk.get(0).x());
      chunk.forEach(run -> runs.add(new Run(run.text(), run.style(), run.x() + move, run.y())));
      // y だけを書いた次のかたまりは、揃える前の位置から続ける（Chrome と同じ）。
      x = cursor;
      start = end;
    }
    return runs;
  }

  private static double anchorShift(String textAnchor, double width) {
    return switch (textAnchor) {
      case "middle" -> -width / 2;
      case "end" -> -width;
      default -> 0;
    };
  }
}
