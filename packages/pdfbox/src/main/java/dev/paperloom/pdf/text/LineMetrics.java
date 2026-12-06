package dev.paperloom.pdf.text;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 1行の高さとベースラインの位置（px）。
 *
 * <ul>
 *   <li>書体の上の高さと下の深さは hhea の値を px に直し、整数に丸める
 *   <li>行の高さとの差（ハーフレディング）の半分を、整数に切り捨てて上に足す
 *   <li>1行に複数の書体（代わりのフォント）があるときは、すべてを囲む高さにする
 * </ul>
 *
 * @param heightPx 行の高さ
 * @param baselinePx 行の上端からベースラインまでの距離
 */
public record LineMetrics(double heightPx, double baselinePx) {

  /**
   * Chrome の長さの単位（LayoutUnit）の、1px あたりの数。Chrome は配置の長さを 1/64 px の固定小数点で持つので、
   * 同じ位置に描くには、行の高さ・揃え・表の列の幅などを同じ単位に丸める。
   */
  public static final int LAYOUT_UNITS_PER_PX = 64;

  /** 行の高さを決める。primary は文字の枠の書体（文字がなくても行の高さに効く）。 */
  public static LineMetrics of(ShapedText line, FontFace primary, TextStyle style) {
    Set<FontFace> faces = new LinkedHashSet<>();
    faces.add(primary);
    line.glyphs().forEach(glyph -> faces.add(glyph.face()));
    double lineHeightPx = style.lineHeightPx();
    double above = Double.NEGATIVE_INFINITY;
    double below = Double.NEGATIVE_INFINITY;
    for (FontFace face : faces) {
      double[] ascentDescent = roundedAscentDescent(face, style.sizePx());
      double halfLeading = toLayoutUnit((lineHeightPx - (ascentDescent[0] + ascentDescent[1])) / 2);
      double ascent = ascentDescent[0] + Math.floor(halfLeading);
      above = Math.max(above, ascent);
      below = Math.max(below, lineHeightPx - ascent);
    }
    return new LineMetrics(above + below, above);
  }

  /**
   * 縦書きの列の、右端から中心（中央のベースライン）までの距離（px）。
   * 横書きと同じく上の高さと下の深さを整数に丸め、ハーフレディングを切り捨てて足し、
   * 字の高さ（上の高さ＋下の深さ）の中央を列の中心にする（Chrome で確かめた値）。
   */
  public static double centralBaselinePx(FontFace primary, TextStyle style) {
    double[] ascentDescent = roundedAscentDescent(primary, style.sizePx());
    double height = ascentDescent[0] + ascentDescent[1];
    double halfLeading = toLayoutUnit((style.lineHeightPx() - height) / 2);
    return Math.floor(halfLeading) + height / 2;
  }

  /**
   * 書体の上の高さと下の深さ（px）を整数に丸める。文字の大きさは 1/64 px に切り捨ててから掛ける
   * （フォントの拡大縮小を 1/64 px 単位で指定するため）。
   */
  static double[] roundedAscentDescent(FontFace face, double sizePx) {
    double scaledSize = toLayoutUnit(sizePx);
    double exactAscent = face.ascentEm() * scaledSize;
    double exactDescent = face.descentEm() * scaledSize;
    return new double[] {Math.floor(exactAscent + 0.5), Math.floor(exactDescent + 0.5)};
  }

  /** 長さを 1/64 px の単位に切り捨てる（計算の誤差で 1/64 px 足りなくならないよう、わずかに足してから）。 */
  public static double toLayoutUnit(double px) {
    return Math.floor(px * LAYOUT_UNITS_PER_PX + 1e-6) / LAYOUT_UNITS_PER_PX;
  }

  /** mm の長さを px にして、1/64 px の単位に切り捨てる（帳票定義の長さを、Chrome の配置と同じ値にする）。 */
  public static double mmToLayoutUnit(double mm) {
    return toLayoutUnit(Units.mmToPx(mm));
  }
}
