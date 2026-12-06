package dev.paperloom.pdf.geometry;

/**
 * 円弧を3次ベジェ曲線で近似するための値。帳票の角の丸み（draw の Canvas）と SVG の図形（svg の SvgShapes）で同じ値を
 * 使い、どちらで描いても同じ形にする。
 */
public final class BezierArc {

  /** 4分の1の円弧を3次ベジェ曲線にするときの、端点から制御点までの距離の、半径に対する比（4(√2−1)/3）。 */
  public static final double KAPPA = 0.5522847498;

  private BezierArc() {}
}
