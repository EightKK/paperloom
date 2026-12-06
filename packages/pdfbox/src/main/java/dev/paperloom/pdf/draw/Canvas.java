package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.text.Units;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.util.Matrix;

/**
 * PDF のページに描く。座標は用紙の左上を原点にした mm で受け取り、PDF の座標（左下が原点の pt）に直す。
 * PDFBox の例外（IOException）は UncheckedIOException に包む。
 */
public final class Canvas {

  /** 角を丸めるときの、円弧をベジェ曲線で近似する係数。 */
  private static final double KAPPA = 0.5522847498;

  private final PDPageContentStream stream;
  private final double pageHeightMm;

  public Canvas(PDPageContentStream stream, double pageHeightMm) {
    this.stream = stream;
    this.pageHeightMm = pageHeightMm;
  }

  /** 描画の状態（色・線・切り抜き）を保存する。restore と対にする。 */
  public void save() {
    run(stream::saveGraphicsState);
  }

  public void restore() {
    run(stream::restoreGraphicsState);
  }

  /** 以降の描画を、点（cx, cy。mm）を中心に時計回りに degrees 度回す（save・restore の間で使う）。 */
  public void rotate(double cx, double cy, double degrees) {
    run(
        () -> {
          Matrix matrix = Matrix.getTranslateInstance(px(cx), py(cy));
          matrix.concatenate(Matrix.getRotateInstance(Math.toRadians(-degrees), 0, 0));
          matrix.concatenate(Matrix.getTranslateInstance(-px(cx), -py(cy)));
          stream.transform(matrix);
        });
  }

  /** 以降の描画を、右へ dx・下へ dy（mm）ずらす（save・restore の間で使う）。 */
  public void translate(double dx, double dy) {
    if (dx == 0 && dy == 0) {
      return;
    }
    run(() -> stream.transform(Matrix.getTranslateInstance(pt(dx), -pt(dy))));
  }

  /** 以降の塗りと線の不透明度（0〜1）。save・restore の間で使う。 */
  public void opacity(double alpha) {
    run(
        () -> {
          PDExtendedGraphicsState state = new PDExtendedGraphicsState();
          state.setNonStrokingAlphaConstant((float) alpha);
          state.setStrokingAlphaConstant((float) alpha);
          stream.setGraphicsStateParameters(state);
        });
  }

  /** 以降の描画を四角形の中に切り抜く（save・restore の間で使う）。 */
  public void clip(Rect rect) {
    run(
        () -> {
          addRect(rect);
          stream.clip();
        });
  }

  public void fillRect(Rect rect, String color) {
    run(
        () -> {
          setFill(color);
          addRect(rect);
          stream.fill();
        });
  }

  /** 角の丸い四角形を塗る・線で囲む。fill・stroke が null なら、その描画をしない。 */
  public void roundRect(Rect rect, double radiusMm, String fill, String stroke, double strokeMm) {
    run(
        () -> {
          if (fill != null) {
            setFill(fill);
            addRoundRect(rect, radiusMm);
            stream.fill();
          }
          if (stroke != null && strokeMm > 0) {
            setStroke(stroke, strokeMm);
            stream.setLineDashPattern(new float[0], 0);
            addRoundRect(rect, radiusMm);
            stream.stroke();
          }
        });
  }

  /**
   * 線を引く。
   *
   * @param dashMm 破線の長さと間隔（mm）。実線なら空
   * @param cap 線の端の形（0：切り落とし、1：丸、2：四角）
   */
  public void line(
      double x1, double y1, double x2, double y2, double widthMm, String color, double[] dashMm, int cap) {
    run(
        () -> {
          setStroke(color, widthMm);
          stream.setLineCapStyle(cap);
          float[] dash = new float[dashMm.length];
          for (int index = 0; index < dashMm.length; index++) {
            dash[index] = (float) Units.mmToPt(dashMm[index]);
          }
          stream.setLineDashPattern(dash, 0);
          stream.moveTo(px(x1), py(y1));
          stream.lineTo(px(x2), py(y2));
          stream.stroke();
          stream.setLineDashPattern(new float[0], 0);
          stream.setLineCapStyle(0);
        });
  }

  /** フォーム XObject（SVG を変換したもの）を、その BBox が枠いっぱいになるように描く。 */
  public void form(PDFormXObject form, Rect rect) {
    run(
        () -> {
          stream.saveGraphicsState();
          float sx = pt(rect.width()) / form.getBBox().getWidth();
          float sy = pt(rect.height()) / form.getBBox().getHeight();
          stream.transform(new Matrix(sx, 0, 0, sy, px(rect.x()), py(rect.bottom())));
          stream.drawForm(form);
          stream.restoreGraphicsState();
        });
  }

  public void image(PDImageXObject image, Rect rect) {
    run(() -> stream.drawImage(image, px(rect.x()), py(rect.bottom()), pt(rect.width()), pt(rect.height())));
  }

  /**
   * 文字を描く。
   *
   * @param x 1文字目の左端（mm）
   * @param baseline ベースライン（mm）
   * @param letterSpacingMm 文字の後ろに足す間隔
   * @param syntheticBold 太字の書体がないとき、線で太らせるか
   */
  public void text(
      String text,
      PDFont font,
      double sizePt,
      double x,
      double baseline,
      String color,
      double letterSpacingMm,
      boolean syntheticBold) {
    text(text, font, sizePt, x, baseline, color, letterSpacingMm, syntheticBold, 0);
  }

  /**
   * 文字を、ベースラインの始まりの点を中心に時計回りに angleDeg 度回して描く。
   * 縦書きで英数字を横に倒すときは 90 度にする。
   */
  public void text(
      String text,
      PDFont font,
      double sizePt,
      double x,
      double baseline,
      String color,
      double letterSpacingMm,
      boolean syntheticBold,
      double angleDeg) {
    run(
        () -> {
          stream.beginText();
          stream.setFont(font, (float) sizePt);
          setFill(color);
          if (letterSpacingMm != 0) {
            stream.setCharacterSpacing(pt(letterSpacingMm));
          }
          if (syntheticBold) {
            setStroke(color, sizePt * 0.03 / Units.PT_PER_MM);
            stream.setRenderingMode(RenderingMode.FILL_STROKE);
          }
          Matrix matrix = Matrix.getTranslateInstance(px(x), py(baseline));
          if (angleDeg != 0) {
            matrix.concatenate(Matrix.getRotateInstance(Math.toRadians(-angleDeg), 0, 0));
          }
          stream.setTextMatrix(matrix);
          stream.showText(text);
          stream.endText();
          if (letterSpacingMm != 0) {
            stream.setCharacterSpacing(0);
          }
          if (syntheticBold) {
            stream.setRenderingMode(RenderingMode.FILL);
          }
        });
  }

  private void addRect(Rect rect) throws IOException {
    stream.addRect(px(rect.x()), py(rect.bottom()), pt(rect.width()), pt(rect.height()));
  }

  private void addRoundRect(Rect rect, double radiusMm) throws IOException {
    double r = Math.min(Math.max(radiusMm, 0), Math.min(rect.width(), rect.height()) / 2);
    if (r <= 0) {
      addRect(rect);
      return;
    }
    double k = r * KAPPA;
    double left = rect.x();
    double top = rect.y();
    double right = rect.right();
    double bottom = rect.bottom();
    stream.moveTo(px(left + r), py(top));
    stream.lineTo(px(right - r), py(top));
    stream.curveTo(px(right - r + k), py(top), px(right), py(top + r - k), px(right), py(top + r));
    stream.lineTo(px(right), py(bottom - r));
    stream.curveTo(px(right), py(bottom - r + k), px(right - r + k), py(bottom), px(right - r), py(bottom));
    stream.lineTo(px(left + r), py(bottom));
    stream.curveTo(px(left + r - k), py(bottom), px(left), py(bottom - r + k), px(left), py(bottom - r));
    stream.lineTo(px(left), py(top + r));
    stream.curveTo(px(left), py(top + r - k), px(left + r - k), py(top), px(left + r), py(top));
    stream.closePath();
  }

  private void setFill(String color) throws IOException {
    float[] rgb = Colors.rgb(color);
    stream.setNonStrokingColor(rgb[0], rgb[1], rgb[2]);
  }

  private void setStroke(String color, double widthMm) throws IOException {
    float[] rgb = Colors.rgb(color);
    stream.setStrokingColor(rgb[0], rgb[1], rgb[2]);
    stream.setLineWidth(pt(widthMm));
  }

  private float px(double xMm) {
    return pt(xMm);
  }

  private float py(double yMm) {
    return pt(pageHeightMm - yMm);
  }

  private static float pt(double mm) {
    return (float) Units.mmToPt(mm);
  }

  private interface PdfAction {
    void run() throws IOException;
  }

  private static void run(PdfAction action) {
    try {
      action.run();
    } catch (IOException error) {
      throw new UncheckedIOException("PDF に描けません", error);
    }
  }
}
