package dev.paperloom.pdf.svg;

/**
 * 1回の描画（{@link SvgRenderer#toForm()}）で描く量を数え、上限を超えたら読み込みの誤り（IllegalArgumentException）に
 * する。要素・パスの命令・文字・グラデーションの色の区切りを数える。
 */
final class SvgDrawBudget {

  /**
   * 描く量の上限。use は参照した先を何度でも描くので、1KB ほどの SVG でも 10 個ずつ 7 段に参照すると 1 千万個の図形
   * （1GB 近い PDF）になる。PDF から変換した細かい図面でも数十万ほどなので、その数倍にした（PDF の中身で数十 MB まで）。
   */
  static final long MAX_DRAW_WORK = 2_000_000;

  private long work;

  /** 描く量を数える。上限を超えたら IllegalArgumentException（use で同じ図形を何度も描く SVG を止める）。 */
  void count(long amount) {
    work += amount;
    if (work > MAX_DRAW_WORK) {
      throw new IllegalArgumentException("SVG の描く量が多すぎます（要素・パスの命令・文字で " + MAX_DRAW_WORK + " まで）");
    }
  }
}
