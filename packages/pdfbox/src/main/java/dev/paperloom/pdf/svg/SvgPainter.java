package dev.paperloom.pdf.svg;

import java.io.IOException;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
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

  /** 以降の塗りと線の不透明度（1 なら何もしない）。グラデーション（SvgGradients）と文字（SvgText）でも使う。 */
  static void alpha(double alpha, PDPageContentStream out) throws IOException {
    if (alpha >= 1) {
      return;
    }
    PDExtendedGraphicsState state = new PDExtendedGraphicsState();
    state.setNonStrokingAlphaConstant((float) alpha);
    state.setStrokingAlphaConstant((float) alpha);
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
    if (!style.stroke.isNone() && style.strokeWidth > 0 && style.stroke.color() != null) {
      stroke(segments, style, out);
    }
  }

  private void fill(List<SvgPath.Segment> segments, SvgStyle style, PDPageContentStream out) throws IOException {
    out.saveGraphicsState();
    if (style.fill.gradientId() != null) {
      if (addPath(segments, out)) {
        if (style.evenOdd) {
          out.clipEvenOdd();
        } else {
          out.clip();
        }
        gradients.fill(style.fill.gradientId(), SvgPath.bounds(segments), style.opacity * style.fillOpacity, out);
      }
    } else {
      SvgColor color = style.fill.color();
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
    SvgColor color = style.stroke.color();
    alpha(style.opacity * style.strokeOpacity * color.alpha(), out);
    out.setStrokingColor(color.red(), color.green(), color.blue());
    out.setLineWidth((float) style.strokeWidth);
    out.setLineCapStyle(style.lineCap);
    out.setLineJoinStyle(style.lineJoin);
    out.setMiterLimit((float) style.miterLimit);
    if (style.dashArray.length > 0) {
      float[] dash = new float[style.dashArray.length % 2 == 0 ? style.dashArray.length : style.dashArray.length * 2];
      for (int index = 0; index < dash.length; index++) {
        dash[index] = (float) style.dashArray[index % style.dashArray.length];
      }
      out.setLineDashPattern(dash, (float) style.dashOffset);
    }
    if (addPath(segments, out)) {
      out.stroke();
    }
    out.restoreGraphicsState();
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
