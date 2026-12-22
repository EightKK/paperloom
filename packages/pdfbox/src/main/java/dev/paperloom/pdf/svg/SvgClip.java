package dev.paperloom.pdf.svg;

import java.awt.geom.Area;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.util.Matrix;
import org.w3c.dom.Element;

/**
 * clipPath の中の図形から、切り抜く領域を作る。中の use の参照先、図形・use・clipPath の transform、clipPathUnits、
 * clip-rule に対応する。
 *
 * <p>領域は中の図形の和なので、1つのパスにまとめても重なりが打ち消し合わないよう、図形の向きをそろえてつなぐ。
 */
final class SvgClip {

  /** 偶奇の規則の図形を、ほかの図形とまとめられる形に直すときの命令の数の上限。直す時間は数の2乗で増える。 */
  private static final int MAX_EVEN_ODD_SEGMENTS = 200;

  /** 切り抜く領域。segments が空なら、何も描かない。 */
  record Region(List<SvgPath.Segment> segments, boolean evenOdd) {}

  /** 中の図形1つ。座標は、切り抜く要素の座標に直したもの。 */
  private record Part(List<SvgPath.Segment> segments, boolean evenOdd) {}

  private final Map<String, Element> ids;
  private final SvgStyleSheet styleSheet;
  private final SvgDrawBudget budget;

  SvgClip(Map<String, Element> ids, SvgStyleSheet styleSheet, SvgDrawBudget budget) {
    this.ids = ids;
    this.styleSheet = styleSheet;
    this.budget = budget;
  }

  /**
   * 要素を切り抜く領域。clip-path の指定がない・参照先がない・扱えない指定（中に文字がある、囲みの分からない要素の
   * objectBoundingBox）なら null（切り抜かない）。
   *
   * @param box 切り抜く要素の囲み [x, y, 幅, 高さ]。基本図形でなければ null
   */
  Region regionFor(SvgStyle target, double[] box) {
    Element clipPath = target.clipPath == null ? null : ids.get(target.clipPath);
    if (clipPath == null || !SvgElements.tag(clipPath).equals("clipPath")) {
      return null;
    }
    boolean boxUnits = clipPath.getAttribute("clipPathUnits").equals("objectBoundingBox");
    if (boxUnits && box == null) {
      return null;
    }
    Matrix matrix = transformOf(clipPath);
    if (boxUnits) {
      matrix = SvgGeometry.matrix(box[2], 0, 0, box[3], box[0], box[1]).multiply(matrix);
    }
    SvgStyle style = inheritedStyle(clipPath);
    style.viewport = boxUnits ? new double[] {1, 1} : target.viewport;
    List<Part> parts = new ArrayList<>();
    for (Element child : SvgElements.elements(clipPath)) {
      if (!collect(child, style, matrix, true, parts)) {
        return null;
      }
    }
    return union(parts);
  }

  /** clip-rule などは clipPath の外側の要素（ルートの svg など）からも引き継ぐ。切り抜く要素からは引き継がない。 */
  private SvgStyle inheritedStyle(Element element) {
    SvgStyle parent = element.getParentNode() instanceof Element outer ? inheritedStyle(outer) : new SvgStyle();
    return SvgStyle.of(element, parent, styleSheet.declarationsOf(element));
  }

  /**
   * 中の要素の図形を足す。
   *
   * @param followUse use の参照先をたどるか（SVG の仕様で、参照できるのは図形だけ。use の先の use はたどらない）
   * @return 扱えない要素（文字）なら false
   */
  private boolean collect(Element element, SvgStyle parentStyle, Matrix matrix, boolean followUse, List<Part> parts) {
    budget.count(1);
    SvgStyle style = SvgStyle.of(element, parentStyle, styleSheet.declarationsOf(element));
    if (style.displayNone) {
      return true;
    }
    Matrix own = transformOf(element).multiply(matrix);
    String tag = SvgElements.tag(element);
    if (tag.equals("use")) {
      Element target = ids.get(SvgElements.href(element));
      double x = SvgGeometry.length(element.getAttribute("x"), 0, style.viewportWidth());
      double y = SvgGeometry.length(element.getAttribute("y"), 0, style.viewportHeight());
      return target == null || !followUse || collect(target, style, SvgGeometry.matrix(1, 0, 0, 1, x, y).multiply(own), false, parts);
    }
    if (tag.equals("text")) {
      return false;
    }
    List<SvgPath.Segment> shape = SvgShapes.of(element, style);
    if (shape != null && !shape.isEmpty() && style.visible) {
      budget.count(shape.size());
      parts.add(new Part(SvgPath.transformed(shape, own), style.clipEvenOdd));
    }
    return true;
  }

  private static Matrix transformOf(Element element) {
    return SvgGeometry.transform(element.getAttribute("transform"));
  }

  private Region union(List<Part> parts) {
    if (parts.size() == 1) {
      return new Region(parts.get(0).segments(), parts.get(0).evenOdd());
    }
    List<SvgPath.Segment> all = new ArrayList<>();
    for (Part part : parts) {
      all.addAll(SvgPath.clockwise(part.evenOdd() ? nonZero(part.segments()) : part.segments()));
    }
    return new Region(all, false);
  }

  /** 偶奇の規則で塗る図形を、同じ領域を非ゼロの規則で塗る図形に直す。大きすぎる図形は直さない（穴が埋まることがある）。 */
  private List<SvgPath.Segment> nonZero(List<SvgPath.Segment> segments) {
    if (segments.size() > MAX_EVEN_ODD_SEGMENTS) {
      return segments;
    }
    budget.count((long) segments.size() * segments.size());
    return SvgOutline.fromShape(new Area(SvgOutline.toPath(segments, true)));
  }
}
