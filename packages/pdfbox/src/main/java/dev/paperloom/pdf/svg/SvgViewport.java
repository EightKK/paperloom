package dev.paperloom.pdf.svg;

import java.io.IOException;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.util.Matrix;
import org.w3c.dom.Element;

/** viewBox と、入れ子の svg・symbol のビューポート（中の座標を枠に合わせる変換と、長さの百分率の基準）。 */
final class SvgViewport {

  private SvgViewport() {}

  /**
   * viewBox の4つの数。書かれていない・読めない・幅か高さが負・単精度（PDF の数）に収まらないときは null
   * （SVG の仕様で、誤った viewBox は書かれていないものとして扱う）。幅か高さが 0 なら、そのまま返す（何も描かない）。
   */
  static double[] viewBoxOf(Element element) {
    double[] box = SvgGeometry.allNumbers(element.getAttribute("viewBox"));
    if (box == null || box.length != 4 || box[2] < 0 || box[3] < 0) {
      return null;
    }
    boolean usable = SvgGeometry.isUsable(box[0] + box[2]) && SvgGeometry.isUsable(box[1] + box[3]);
    return usable ? box : null;
  }

  /**
   * 入れ子の svg・symbol のビューポート。viewBox と幅・高さがあれば viewBox を枠に合わせる。中の長さの百分率は
   * viewBox（なければ幅・高さ）に対する割合にする。
   */
  static void apply(double[] box, double width, double height, SvgStyle style, PDPageContentStream out) throws IOException {
    if (box != null && width > 0 && height > 0) {
      Matrix matrix =
          SvgGeometry.matrix(width / box[2], 0, 0, height / box[3], -box[0] * width / box[2], -box[1] * height / box[3]);
      if (SvgGeometry.isUsable(matrix)) {
        out.transform(matrix);
      }
    }
    if (box != null) {
      style.viewport = new double[] {box[2], box[3]};
    } else if (width > 0 && height > 0) {
      style.viewport = new double[] {width, height};
    }
  }

  /** 幅・高さが 0 と書かれているか（SVG の仕様で描かない）。負の値は誤りなので、書かれていないものとして扱う。 */
  static boolean isZero(Element element, String name, double value) {
    return element.hasAttribute(name) && value == 0;
  }

  /** viewBox の幅か高さが 0 か（SVG の仕様で描かない）。 */
  static boolean isEmpty(double[] box) {
    return box != null && (box[2] == 0 || box[3] == 0);
  }
}
