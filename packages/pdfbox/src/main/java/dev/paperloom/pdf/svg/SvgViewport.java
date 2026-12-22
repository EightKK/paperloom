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
   * 入れ子の svg・symbol の枠に、中の座標を合わせる。viewBox は preserveAspectRatio に従って枠に収め、枠からはみ出す中身は
   * overflow が visible でなければ切る。中の長さの百分率は viewBox（なければ枠）に対する割合にする。
   *
   * @param element 枠を作る要素（svg か symbol）。viewBox と preserveAspectRatio を読む
   * @param sized 幅と高さを書いた要素（svg 自身か、symbol を参照する use）。書かれていなければ外側の枠と同じ大きさ
   * @param style element の見た目。viewport を中の座標のものに変える
   * @return 描くか。枠か viewBox の大きさが 0 なら描かない（SVG の仕様）
   */
  static boolean enter(Element element, Element sized, SvgStyle style, PDPageContentStream out) throws IOException {
    double width = sizeOf(sized, "width", style.viewportWidth());
    double height = sizeOf(sized, "height", style.viewportHeight());
    double[] box = viewBoxOf(element);
    if (width == 0 || height == 0 || isEmpty(box)) {
      return false;
    }
    if (!style.overflowVisible) {
      out.addRect(0, 0, (float) width, (float) height);
      out.clip();
    }
    if (box == null) {
      style.viewport = new double[] {width, height};
      return true;
    }
    SvgPlacement placement = SvgPlacement.of(element.getAttribute("preserveAspectRatio"), box[2], box[3], width, height);
    double scaleX = placement.width() / box[2];
    double scaleY = placement.height() / box[3];
    Matrix matrix =
        SvgGeometry.matrix(scaleX, 0, 0, scaleY, placement.x() - box[0] * scaleX, placement.y() - box[1] * scaleY);
    style.viewport = new double[] {box[2], box[3]};
    if (!SvgGeometry.isUsable(matrix)) {
      return false;
    }
    out.transform(matrix);
    return true;
  }

  /** 枠の幅か高さ。書かれていない・読めない・負の値は、外側の枠と同じ大きさ（100%）にする。 */
  private static double sizeOf(Element element, String name, double outer) {
    return SvgValues.nonNegative(SvgGeometry.length(element.getAttribute(name), -1, outer), outer);
  }

  /** viewBox の幅か高さが 0 か（SVG の仕様で描かない）。 */
  static boolean isEmpty(double[] box) {
    return box != null && (box[2] == 0 || box[3] == 0);
  }
}
