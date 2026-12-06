package dev.paperloom.pdf.text;

/**
 * 文字の見た目。
 *
 * @param fontKey 帳票定義の書体のキー（gothic など）
 * @param bold 太字か
 * @param sizePt 文字の大きさ（pt）
 * @param lineHeight 行の高さ（文字の大きさに対する倍率）
 * @param letterSpacingEm 文字の間に足す間隔（文字の大きさに対する倍率。CSS の letter-spacing）
 */
public record TextStyle(
    String fontKey, boolean bold, double sizePt, double lineHeight, double letterSpacingEm) {

  public TextStyle withSize(double newSizePt) {
    return new TextStyle(fontKey, bold, newSizePt, lineHeight, letterSpacingEm);
  }

  public double sizePx() {
    return Units.ptToPx(sizePt);
  }

  /**
   * 1行の高さ（px）。文字の大きさを 1/64 px に丸めてから倍率を掛け、1/64 px に切り捨てる。
   */
  public double lineHeightPx() {
    double roundedSize = Math.round(sizePx() * LineMetrics.LAYOUT_UNITS_PER_PX) / (double) LineMetrics.LAYOUT_UNITS_PER_PX;
    return Math.floor(roundedSize * lineHeight * LineMetrics.LAYOUT_UNITS_PER_PX) / LineMetrics.LAYOUT_UNITS_PER_PX;
  }
}
