package dev.paperloom.pdf.draw.canvas;

import dev.paperloom.pdf.geometry.BezierArc;
import dev.paperloom.pdf.text.Units;
import java.awt.geom.AffineTransform;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Point2D;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.Deque;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.util.Matrix;

/**
 * PDF のページに描く。座標は用紙の左上を原点にした mm で受け取り、PDF の座標（左下が原点の pt）に直す。
 * PDFBox の例外（IOException）は UncheckedIOException に包む。
 */
public final class Canvas {

  /** 線の端の形（PDF の線端の様式）：切り落とし。 */
  public static final int CAP_BUTT = 0;
  /** 線の端の形：丸（点線の点を丸くする）。 */
  public static final int CAP_ROUND = 1;
  /** 線の端の形：線の太さの半分だけ伸ばした四角。 */
  public static final int CAP_SQUARE = 2;

  /**
   * 太字の書体がないときに、字の輪郭に引く線の太さ（文字の大きさに対する比）。字を少し太らせて、太字の代わりにする。
   */
  private static final double SYNTHETIC_BOLD_STROKE_EM = 0.03;

  private final PDPageContentStream stream;
  private final double pageHeightMm;

  /**
   * 今の座標（mm）から用紙の座標（左上が原点の mm）への変換。rotate・translate で変わり、save・restore で戻す。
   * バーコードをドットの格子に揃える（{@link #alignToDots(Rect)}）ために持つ。
   */
  private AffineTransform transform = new AffineTransform();

  private final Deque<AffineTransform> savedTransforms = new ArrayDeque<>();

  /** 揃えるドットの格子（1mm あたりのドットの数）。0 なら揃えない。 */
  private double dotsPerMm;

  public Canvas(PDPageContentStream stream, double pageHeightMm) {
    this.stream = stream;
    this.pageHeightMm = pageHeightMm;
  }

  /** 描画の状態（色・線・切り抜き）を保存する。restore と対にする。 */
  public void save() {
    savedTransforms.push(new AffineTransform(transform));
    run(stream::saveGraphicsState);
  }

  public void restore() {
    transform = savedTransforms.pop();
    run(stream::restoreGraphicsState);
  }

  /** 以降の {@link #alignToDots(Rect)} で、この密度（1mm あたりのドットの数）の格子に揃える。 */
  public void alignToDots(double dotsPerMm) {
    this.dotsPerMm = dotsPerMm;
  }

  /**
   * 四角形の左上の角が、用紙の上でドットの格子に乗るように、四角形を最大で半ドットずらす。ラベルプリンタ向けに描くとき
   * （{@link #alignToDots(double)}）だけ動かす。回転が 90 度の倍数でないとき（格子に揃える意味がない）は動かさない。
   */
  public Rect alignToDots(Rect rect) {
    if (dotsPerMm <= 0 || !axisAligned()) {
      return rect;
    }
    Point2D corner = transform.transform(new Point2D.Double(rect.x(), rect.y()), null);
    Point2D delta =
        new Point2D.Double(
            Math.round(corner.getX() * dotsPerMm) / dotsPerMm - corner.getX(),
            Math.round(corner.getY() * dotsPerMm) / dotsPerMm - corner.getY());
    try {
      Point2D local = transform.inverseTransform(delta, null);
      Point2D origin = transform.inverseTransform(new Point2D.Double(0, 0), null);
      return new Rect(
          rect.x() + local.getX() - origin.getX(), rect.y() + local.getY() - origin.getY(), rect.width(), rect.height());
    } catch (NoninvertibleTransformException error) {
      return rect;
    }
  }

  /** 今の変換が、90 度の倍数の回転と平行移動だけか。 */
  private boolean axisAligned() {
    double tolerance = 1e-9;
    boolean straight = Math.abs(transform.getShearX()) < tolerance && Math.abs(transform.getShearY()) < tolerance;
    boolean quarter = Math.abs(transform.getScaleX()) < tolerance && Math.abs(transform.getScaleY()) < tolerance;
    return straight || quarter;
  }

  /** 以降の描画を、点（cx, cy。mm）を中心に時計回りに degrees 度回す（save・restore の間で使う）。 */
  public void rotate(double cx, double cy, double degrees) {
    run(
        () -> {
          Matrix matrix = Matrix.getTranslateInstance(pdfX(cx), pdfY(cy));
          matrix.concatenate(Matrix.getRotateInstance(Math.toRadians(-degrees), 0, 0));
          matrix.concatenate(Matrix.getTranslateInstance(-pdfX(cx), -pdfY(cy)));
          stream.transform(matrix);
        });
    // 用紙の座標は下向きの y なので、時計回りは正の角度。
    transform.rotate(Math.toRadians(degrees), cx, cy);
  }

  /** 以降の描画を、右へ dx・下へ dy（mm）ずらす（save・restore の間で使う）。 */
  public void translate(double dx, double dy) {
    if (dx == 0 && dy == 0) {
      return;
    }
    run(() -> stream.transform(Matrix.getTranslateInstance(pt(dx), -pt(dy))));
    transform.translate(dx, dy);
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
   * @param cap 線の端の形（CAP_BUTT・CAP_ROUND・CAP_SQUARE）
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
          stream.moveTo(pdfX(x1), pdfY(y1));
          stream.lineTo(pdfX(x2), pdfY(y2));
          stream.stroke();
          stream.setLineDashPattern(new float[0], 0);
          stream.setLineCapStyle(CAP_BUTT);
        });
  }

  /** フォーム XObject（SVG を変換したもの）を、その BBox が枠いっぱいになるように描く。 */
  public void form(PDFormXObject form, Rect rect) {
    run(
        () -> {
          stream.saveGraphicsState();
          float sx = pt(rect.width()) / form.getBBox().getWidth();
          float sy = pt(rect.height()) / form.getBBox().getHeight();
          stream.transform(new Matrix(sx, 0, 0, sy, pdfX(rect.x()), pdfY(rect.bottom())));
          stream.drawForm(form);
          stream.restoreGraphicsState();
        });
  }

  public void image(PDImageXObject image, Rect rect) {
    run(() -> stream.drawImage(image, pdfX(rect.x()), pdfY(rect.bottom()), pt(rect.width()), pt(rect.height())));
  }

  /**
   * EXIF の向き（1〜8）を直して、画像を枠いっぱいに描く。枠は直した後の向きの大きさ。
   * 画素は作り直さず、画像を置く行列で回す・反転する（JPEG のデータをそのまま使うので、画質も大きさも変わらない）。
   */
  public void image(PDImageXObject image, Rect rect, int orientation) {
    if (orientation <= 1 || orientation > 8) {
      image(image, rect);
      return;
    }
    // 画像の単位の正方形の点（s 右・t 上。保存した向き）が、枠の中の点（u 右・v 上。直した向き）のどこに来るか。
    // u = a*s + b*t + e、v = c*s + d*t + f。向きごとの係数（a, b, e, c, d, f）。
    int[] k = ORIENTATION_COEFFICIENTS[orientation - 2];
    float w = pt(rect.width());
    float h = pt(rect.height());
    Matrix matrix =
        new Matrix(w * k[0], h * k[3], w * k[1], h * k[4], pdfX(rect.x()) + w * k[2], pdfY(rect.bottom()) + h * k[5]);
    run(() -> stream.drawImage(image, matrix));
  }

  /** 向き 2〜8 の係数。1 は直さないのでここにない。 */
  private static final int[][] ORIENTATION_COEFFICIENTS = {
    {-1, 0, 1, 0, 1, 0}, // 2 左右反転
    {-1, 0, 1, 0, -1, 1}, // 3 180 度
    {1, 0, 0, 0, -1, 1}, // 4 上下反転
    {0, -1, 1, -1, 0, 1}, // 5 左上から右下の線で反転
    {0, 1, 0, -1, 0, 1}, // 6 時計回りに 90 度
    {0, 1, 0, 1, 0, 0}, // 7 右上から左下の線で反転
    {0, -1, 1, 1, 0, 0}, // 8 反時計回りに 90 度
  };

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
            setStroke(color, sizePt * SYNTHETIC_BOLD_STROKE_EM / Units.PT_PER_MM);
            stream.setRenderingMode(RenderingMode.FILL_STROKE);
          }
          Matrix matrix = Matrix.getTranslateInstance(pdfX(x), pdfY(baseline));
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
    stream.addRect(pdfX(rect.x()), pdfY(rect.bottom()), pt(rect.width()), pt(rect.height()));
  }

  private void addRoundRect(Rect rect, double radiusMm) throws IOException {
    double r = Math.min(Math.max(radiusMm, 0), Math.min(rect.width(), rect.height()) / 2);
    if (r <= 0) {
      addRect(rect);
      return;
    }
    double k = r * BezierArc.KAPPA;
    double left = rect.x();
    double top = rect.y();
    double right = rect.right();
    double bottom = rect.bottom();
    stream.moveTo(pdfX(left + r), pdfY(top));
    stream.lineTo(pdfX(right - r), pdfY(top));
    stream.curveTo(pdfX(right - r + k), pdfY(top), pdfX(right), pdfY(top + r - k), pdfX(right), pdfY(top + r));
    stream.lineTo(pdfX(right), pdfY(bottom - r));
    stream.curveTo(pdfX(right), pdfY(bottom - r + k), pdfX(right - r + k), pdfY(bottom), pdfX(right - r), pdfY(bottom));
    stream.lineTo(pdfX(left + r), pdfY(bottom));
    stream.curveTo(pdfX(left + r - k), pdfY(bottom), pdfX(left), pdfY(bottom - r + k), pdfX(left), pdfY(bottom - r));
    stream.lineTo(pdfX(left), pdfY(top + r));
    stream.curveTo(pdfX(left), pdfY(top + r - k), pdfX(left + r - k), pdfY(top), pdfX(left + r), pdfY(top));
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

  /** 用紙の左端からの位置（mm）を、PDF の座標（左下が原点の pt）の x にする。 */
  private float pdfX(double xMm) {
    return pt(xMm);
  }

  /** 用紙の上端からの位置（mm）を、PDF の座標（左下が原点の pt。上が正）の y にする。 */
  private float pdfY(double yMm) {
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
