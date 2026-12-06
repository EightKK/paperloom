package dev.paperloom.pdf.text;

/**
 * 長さの単位の変換。文字の配置は px（1/96 インチ）で計算し、描くときに mm・pt に直す。
 * 行の高さやベースラインを px の整数に丸める規則があるため。
 */
public final class Units {

  public static final double MM_PER_INCH = 25.4;
  public static final double PX_PER_MM = 96 / MM_PER_INCH;
  public static final double PT_PER_MM = 72 / MM_PER_INCH;
  public static final double PX_PER_PT = 96.0 / 72.0;

  private Units() {}

  public static double mmToPx(double mm) {
    return mm * PX_PER_MM;
  }

  public static double pxToMm(double px) {
    return px / PX_PER_MM;
  }

  public static double ptToPx(double pt) {
    return pt * PX_PER_PT;
  }

  public static double ptToMm(double pt) {
    return pt / PT_PER_MM;
  }

  public static double mmToPt(double mm) {
    return mm * PT_PER_MM;
  }
}
