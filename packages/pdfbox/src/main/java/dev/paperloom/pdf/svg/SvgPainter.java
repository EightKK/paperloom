package dev.paperloom.pdf.svg;

import java.io.IOException;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.w3c.dom.Element;

/**
 * パスの命令の並び（{@link SvgPath.Segment}）を、PDF の塗り・線・切り抜きとして書く。
 * グラデーションの塗りは {@link SvgGradients} に任せる。
 */
final class SvgPainter {

  private final SvgGradients gradients;
  private final SvgDrawBudget budget;

  SvgPainter(SvgGradients gradients, SvgDrawBudget budget) {
    this.gradients = gradients;
    this.budget = budget;
  }

  /** 以降の塗りと線の不透明度（1 なら何もしない）。グラデーション（SvgGradients）でも使う。 */
  static void alpha(double alpha, PDPageContentStream out) throws IOException {
    alpha(alpha, alpha, out);
  }

  private static void alpha(double fill, double stroke, PDPageContentStream out) throws IOException {
    if (fill >= 1 && stroke >= 1) {
      return;
    }
    PDExtendedGraphicsState state = new PDExtendedGraphicsState();
    state.setNonStrokingAlphaConstant((float) fill);
    state.setStrokingAlphaConstant((float) stroke);
    out.setGraphicsStateParameters(state);
  }

  /** clipPath の中の図形で、以降の描画を切り抜く。描ける図形がなければ切り抜かない。 */
  void clip(Element clipPath, SvgStyle style, PDPageContentStream out) throws IOException {
    boolean any = false;
    for (Element child : SvgElements.elements(clipPath)) {
      List<SvgPath.Segment> segments =
          switch (SvgElements.tag(child)) {
            case "path" -> SvgPath.parse(child.getAttribute("d"));
            case "rect" -> SvgShapes.rect(child, style);
            case "circle" -> SvgShapes.ellipse(child, true, style);
            case "ellipse" -> SvgShapes.ellipse(child, false, style);
            case "polygon" -> SvgShapes.poly(child, true);
            default -> List.of();
          };
      if (child.hasAttribute("transform")) {
        segments = SvgPath.transformed(segments, SvgGeometry.transform(child.getAttribute("transform")));
      }
      any |= addPath(segments, out);
    }
    if (any) {
      out.clip();
    }
  }

  /** 図形を塗り、線を引く。グラデーションは図形で切り抜いてから描く。 */
  void shape(List<SvgPath.Segment> segments, SvgStyle style, PDPageContentStream out, boolean fillable) throws IOException {
    if (!style.visible || segments.isEmpty()) {
      return;
    }
    if (fillable && !style.fill.isNone()) {
      fill(segments, style, out);
    }
    if (style.hasStroke()) {
      stroke(segments, style, out);
    }
  }

  /**
   * 文字を塗り、線を引く。グラデーションの塗りは、字形で切り抜いてからグラデーションを描く。グラデーションの線は、字形の
   * 輪郭を持たないので最初の色で引く。
   *
   * @param box text 要素の文字全体の囲み [x, y, 幅, 高さ]（objectBoundingBox のグラデーションの基準）
   * @param glyphs 文字を書く処理（beginText と endText の間で呼ぶ）
   */
  void text(SvgStyle style, double[] box, SvgText.GlyphWriter glyphs, PDPageContentStream out) throws IOException {
    SvgColor stroke = style.hasStroke() ? solidColor(style.stroke) : null;
    String gradient = gradientOf(style.fill);
    if (gradient != null) {
      out.saveGraphicsState();
      showText(RenderingMode.NEITHER_CLIP, glyphs, out);
      gradients.fill(gradient, box, style.opacity * style.fillOpacity, out);
      out.restoreGraphicsState();
    }
    SvgColor fill = gradient == null ? solidColor(style.fill) : null;
    if (fill == null && stroke == null) {
      return;
    }
    out.saveGraphicsState();
    alpha(
        fill == null ? 1 : style.opacity * style.fillOpacity * fill.alpha(),
        stroke == null ? 1 : style.opacity * style.strokeOpacity * stroke.alpha(),
        out);
    if (fill != null) {
      out.setNonStrokingColor(fill.red(), fill.green(), fill.blue());
    }
    if (stroke != null) {
      strokeState(style, stroke, out);
    }
    showText(stroke == null ? RenderingMode.FILL : fill == null ? RenderingMode.STROKE : RenderingMode.FILL_STROKE, glyphs, out);
    out.restoreGraphicsState();
  }

  private static void showText(RenderingMode mode, SvgText.GlyphWriter glyphs, PDPageContentStream out) throws IOException {
    out.beginText();
    if (mode != RenderingMode.FILL) {
      out.setRenderingMode(mode);
    }
    glyphs.write(out);
    out.endText();
  }

  /** グラデーションの id。色の指定や、参照先のグラデーションがないときは null。 */
  private String gradientOf(SvgStyle.Paint paint) {
    return paint.gradientId() != null && gradients.contains(paint.gradientId()) ? paint.gradientId() : null;
  }

  /** 1色で描くときの色。グラデーションなら最初の色。描かない指定なら null。 */
  private SvgColor solidColor(SvgStyle.Paint paint) {
    String gradient = gradientOf(paint);
    return gradient == null ? paint.color() : gradients.firstColor(gradient);
  }

  private void fill(List<SvgPath.Segment> segments, SvgStyle style, PDPageContentStream out) throws IOException {
    out.saveGraphicsState();
    String gradient = gradientOf(style.fill);
    SvgColor color = style.fill.color();
    if (gradient != null) {
      gradient(gradient, segments, style.evenOdd, SvgPath.bounds(segments), style.opacity * style.fillOpacity, out);
    } else if (color != null) {
      alpha(style.opacity * style.fillOpacity * color.alpha(), out);
      out.setNonStrokingColor(color.red(), color.green(), color.blue());
      if (addPath(segments, out)) {
        if (style.evenOdd) {
          out.fillEvenOdd();
        } else {
          out.fill();
        }
      }
    }
    out.restoreGraphicsState();
  }

  private void stroke(List<SvgPath.Segment> segments, SvgStyle style, PDPageContentStream out) throws IOException {
    out.saveGraphicsState();
    String gradient = gradientOf(style.stroke);
    SvgColor color = style.stroke.color();
    if (gradient != null) {
      List<SvgPath.Segment> outline = SvgOutline.ofStroke(segments, style, budget);
      gradient(gradient, outline, false, SvgPath.bounds(segments), style.opacity * style.strokeOpacity, out);
    } else if (color != null) {
      alpha(style.opacity * style.strokeOpacity * color.alpha(), out);
      strokeState(style, color, out);
      if (addPath(segments, out)) {
        out.stroke();
      }
    }
    out.restoreGraphicsState();
  }

  /** 図形で切り抜いて、グラデーションで塗る。box はグラデーションの基準の囲み。 */
  private void gradient(
      String id, List<SvgPath.Segment> segments, boolean evenOdd, double[] box, double alpha, PDPageContentStream out)
      throws IOException {
    if (!addPath(segments, out)) {
      return;
    }
    if (evenOdd) {
      out.clipEvenOdd();
    } else {
      out.clip();
    }
    gradients.fill(id, box, alpha, out);
  }

  /** 線の色・太さ・端・角・破線。 */
  private static void strokeState(SvgStyle style, SvgColor color, PDPageContentStream out) throws IOException {
    out.setStrokingColor(color.red(), color.green(), color.blue());
    out.setLineWidth((float) style.strokeWidth);
    out.setLineCapStyle(style.lineCap);
    out.setLineJoinStyle(style.lineJoin);
    out.setMiterLimit((float) style.miterLimit);
    float[] dash = style.dashPattern();
    if (dash.length > 0) {
      out.setLineDashPattern(dash, (float) style.dashOffset);
    }
  }

  /**
   * パスを足す。描くものがあれば true。図形の位置と大きさを足し合わせて単精度（PDF の数）に収まらなくなった命令からは
   * 書かない（パスのデータの誤りと同じく、手前までを描く）。
   */
  private boolean addPath(List<SvgPath.Segment> segments, PDPageContentStream out) throws IOException {
    budget.count(segments.size());
    boolean any = false;
    boolean open = false;
    for (SvgPath.Segment segment : segments) {
      double[] p = segment.points();
      if (!usable(p)) {
        break;
      }
      switch (segment.type()) {
        case 'M' -> {
          out.moveTo((float) p[0], (float) p[1]);
          open = true;
        }
        case 'L' -> {
          if (open) {
            out.lineTo((float) p[0], (float) p[1]);
            any = true;
          }
        }
        case 'C' -> {
          if (open) {
            out.curveTo((float) p[0], (float) p[1], (float) p[2], (float) p[3], (float) p[4], (float) p[5]);
            any = true;
          }
        }
        default -> {
          if (open) {
            out.closePath();
          }
        }
      }
    }
    return any;
  }

  private static boolean usable(double[] values) {
    for (double value : values) {
      if (!SvgGeometry.isUsable(value)) {
        return false;
      }
    }
    return true;
  }
}
