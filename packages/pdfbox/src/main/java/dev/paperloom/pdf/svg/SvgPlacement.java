package dev.paperloom.pdf.svg;

import java.util.Locale;

/**
 * preserveAspectRatio に従って、枠の中に中身を置く位置と大きさ。枠の左上からの位置で、中身を引き伸ばした後の幅と高さを持つ。
 * 帳票の枠に置く SVG・入れ子の svg・symbol・埋め込みの画像で同じ規則を使う。
 */
public record SvgPlacement(double x, double y, double width, double height) {

  /**
   * @param spec preserveAspectRatio の値。空なら既定の xMidYMid meet（中央に収める）
   */
  public static SvgPlacement of(String spec, double contentWidth, double contentHeight, double frameWidth, double frameHeight) {
    String text = spec.trim().toLowerCase(Locale.ROOT);
    if (text.startsWith("none")) {
      return new SvgPlacement(0, 0, frameWidth, frameHeight);
    }
    double scaleX = frameWidth / contentWidth;
    double scaleY = frameHeight / contentHeight;
    double scale = text.endsWith("slice") ? Math.max(scaleX, scaleY) : Math.min(scaleX, scaleY);
    double width = contentWidth * scale;
    double height = contentHeight * scale;
    String align = text.split("\\s+")[0];
    double alignX = align.startsWith("xmin") ? 0 : align.startsWith("xmax") ? 1 : 0.5;
    double alignY = align.endsWith("ymin") ? 0 : align.endsWith("ymax") ? 1 : 0.5;
    return new SvgPlacement((frameWidth - width) * alignX, (frameHeight - height) * alignY, width, height);
  }
}
