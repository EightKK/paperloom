package dev.paperloom.pdf.draw;

/**
 * 流し込み型の表（table）の2段の明細で、1件（または見出し）の上段と下段の行の高さ（px）。
 *
 * <p>HTML の表で、下段のない列のセル（rowspan="2"）が上段と下段の行の高さの和より高いとき、Chrome は余った高さを
 * 上段と下段に今の高さの比で割り振る。上段の分は 1/64 px（LayoutUnit）に切り捨て、残りを下段に足す。高さが 0 の行には
 * 割り振らず、どちらも 0 なら全部を下段に足す（Chrome の表で測った値と、TierHeightsTest で突き合わせている）。
 *
 * @param upperPx 上段の行の高さ
 * @param lowerPx 下段の行の高さ
 */
record TierHeights(double upperPx, double lowerPx) {

  /** LayoutUnit の 1px あたりの数。 */
  private static final int LAYOUT_UNITS_PER_PX = 64;

  /**
   * 上段と下段の行の高さを決める。高さはどれも、セルの上下の罫線のうちセルに入る分（罫線の半分）と余白を含む。
   *
   * @param upperPx 上段のセルの高さの最大
   * @param lowerPx 下段のセルの高さの最大
   * @param spanningPx 上下2段をつないだセルの高さの最大（そのセルがなければ 0）
   */
  static TierHeights distribute(double upperPx, double lowerPx, double spanningPx) {
    double excess = spanningPx - upperPx - lowerPx;
    if (excess <= 0) {
      return new TierHeights(upperPx, lowerPx);
    }
    long total = toLayoutUnits(upperPx + lowerPx);
    long upperShare = total == 0 ? 0 : toLayoutUnits(excess) * toLayoutUnits(upperPx) / total;
    double upper = upperPx + (double) upperShare / LAYOUT_UNITS_PER_PX;
    return new TierHeights(upper, spanningPx - upper);
  }

  private static long toLayoutUnits(double px) {
    return Math.round(px * LAYOUT_UNITS_PER_PX);
  }
}
