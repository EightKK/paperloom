package dev.paperloom.pdf.svg;

import dev.paperloom.pdf.text.FontSession;
import java.io.IOException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.util.Matrix;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * SVG の要素をたどって描く（{@link SvgRenderer#toForm()} の1回分）。まとまり（g・svg・use）をたどり、要素ごとの見た目と
 * 変換・切り抜きを決めて、図形は {@link SvgPainter}、文字は {@link SvgText}、画像は {@link SvgImages} に描かせる。
 *
 * <p>描くたびに作るので、入れ子の深さ・参照をたどっている use・描く量（{@link SvgDrawBudget}）は描くたびに初めから数える。
 */
final class SvgDrawing {

  private final Map<String, Element> ids;
  private final SvgStyleSheet styleSheet;
  private final SvgPainter painter;
  private final SvgClip clip;
  private final SvgText text;
  private final SvgImages images;
  private final SvgDrawBudget budget = new SvgDrawBudget();
  private final PDPageContentStream out;
  private int depth;
  /** いま描いている use の参照先。参照の輪（自分や互いを参照する use）を見つける。 */
  private final Set<Element> expanding = Collections.newSetFromMap(new IdentityHashMap<>());

  /**
   * @param ids SVG の id と要素（use・clip-path・グラデーションの参照先）
   * @param viewBox ルートの viewBox（userSpaceOnUse のグラデーションの百分率の基準）
   * @param fonts 文字を描く書体。null なら文字を描かない
   * @param images 埋め込みの画像（描くたびに読み直さないよう、SvgRenderer が持ち続ける）
   */
  SvgDrawing(
      Map<String, Element> ids,
      SvgStyleSheet styleSheet,
      double[] viewBox,
      FontSession fonts,
      SvgImages images,
      PDPageContentStream out) {
    this.ids = ids;
    this.styleSheet = styleSheet;
    this.painter = new SvgPainter(new SvgGradients(ids, viewBox, budget::count), budget);
    this.clip = new SvgClip(ids, styleSheet, budget);
    this.text = new SvgText(fonts, styleSheet, painter, budget);
    this.images = images;
    this.out = out;
  }

  /** 子の要素を順に描く。 */
  void children(Element parent, SvgStyle style) throws IOException {
    for (Element child : SvgElements.elements(parent)) {
      element(child, style);
    }
  }

  private void element(Element element, SvgStyle parentStyle) throws IOException {
    String tag = SvgElements.tag(element);
    switch (tag) {
      case "defs", "symbol", "clipPath", "linearGradient", "radialGradient", "style", "title", "desc", "metadata", "mask",
          "pattern", "filter", "marker" -> {
        return;
      }
      default -> {
        // 描く要素。
      }
    }
    if (depth >= SvgRenderer.MAX_DEPTH) {
      throw new IllegalArgumentException("SVG の use の参照が深すぎます（" + SvgRenderer.MAX_DEPTH + " 段まで）");
    }
    budget.count(1);
    SvgStyle style = SvgStyle.of(element, parentStyle, styleSheet.declarationsOf(element));
    if (style.displayNone) {
      return;
    }
    Matrix transform = element.hasAttribute("transform") ? SvgGeometry.transform(element.getAttribute("transform")) : null;
    if (transform != null && !SvgGeometry.isUsable(transform)) {
      // 変換を重ねて単精度（PDF の数）に収まらなくなった要素は、描ける位置にない。
      return;
    }
    depth++;
    out.saveGraphicsState();
    if (transform != null) {
      out.transform(transform);
    }
    List<SvgPath.Segment> shape = SvgShapes.of(element, style);
    SvgClip.Region region = clip.regionFor(style, shape == null || shape.isEmpty() ? null : SvgPath.bounds(shape));
    if (region == null || painter.clip(region, out)) {
      draw(element, shape, style);
    }
    out.restoreGraphicsState();
    depth--;
  }

  /** @param shape 図形の要素の命令の並び。図形の要素でなければ null */
  private void draw(Element element, List<SvgPath.Segment> shape, SvgStyle style) throws IOException {
    String tag = SvgElements.tag(element);
    if (shape != null) {
      painter.shape(shape, style, out, !tag.equals("line"));
      return;
    }
    switch (tag) {
      case "g", "a", "switch" -> children(element, style);
      case "svg" -> nestedSvg(element, style);
      case "use" -> use(element, style);
      case "text" -> text.draw(element, style, out);
      case "image" -> images.draw(element, style, out);
      default -> {
        // 扱わない要素は描かない。
      }
    }
  }

  private void nestedSvg(Element element, SvgStyle style) throws IOException {
    double x = SvgGeometry.length(element.getAttribute("x"), 0, style.viewportWidth());
    double y = SvgGeometry.length(element.getAttribute("y"), 0, style.viewportHeight());
    double width = SvgGeometry.length(element.getAttribute("width"), -1, style.viewportWidth());
    double height = SvgGeometry.length(element.getAttribute("height"), -1, style.viewportHeight());
    double[] box = SvgViewport.viewBoxOf(element);
    if (SvgViewport.isZero(element, "width", width)
        || SvgViewport.isZero(element, "height", height)
        || SvgViewport.isEmpty(box)) {
      // 幅・高さ・viewBox の大きさが 0 の入れ子の svg は、SVG の仕様で描かない。
      return;
    }
    out.transform(SvgGeometry.matrix(1, 0, 0, 1, x, y));
    SvgViewport.apply(box, width, height, style, out);
    children(element, style);
  }

  private void use(Element element, SvgStyle style) throws IOException {
    Element target = ids.get(SvgElements.href(element));
    // 自分を含む要素や、いま参照をたどっている要素を参照する use は、参照の輪になるので描かない（SVG の仕様の誤り）。
    if (target == null || isSelfOrAncestor(target, element) || !expanding.add(target)) {
      return;
    }
    try {
      double x = SvgGeometry.length(element.getAttribute("x"), 0, style.viewportWidth());
      double y = SvgGeometry.length(element.getAttribute("y"), 0, style.viewportHeight());
      out.transform(SvgGeometry.matrix(1, 0, 0, 1, x, y));
      if (SvgElements.tag(target).equals("symbol")) {
        SvgStyle symbolStyle = SvgStyle.of(target, style, styleSheet.declarationsOf(target));
        double[] box = SvgViewport.viewBoxOf(target);
        double width = SvgGeometry.length(element.getAttribute("width"), -1, style.viewportWidth());
        double height = SvgGeometry.length(element.getAttribute("height"), -1, style.viewportHeight());
        if (SvgViewport.isZero(element, "width", width)
            || SvgViewport.isZero(element, "height", height)
            || SvgViewport.isEmpty(box)) {
          return;
        }
        SvgViewport.apply(box, width, height, symbolStyle, out);
        children(target, symbolStyle);
      } else {
        element(target, style);
      }
    } finally {
      expanding.remove(target);
    }
  }

  private static boolean isSelfOrAncestor(Element candidate, Element element) {
    for (Node node = element; node != null; node = node.getParentNode()) {
      if (node == candidate) {
        return true;
      }
    }
    return false;
  }
}
