package dev.paperloom.pdf.draw.canvas;

/**
 * 用紙の左上を原点にした四角形（mm）。
 */
public record Rect(double x, double y, double width, double height) {

  public double right() {
    return x + width;
  }

  public double bottom() {
    return y + height;
  }

  /** この四角形の中の、左上からの位置と大きさで指定した四角形。 */
  public Rect child(double offsetX, double offsetY, double childWidth, double childHeight) {
    return new Rect(x + offsetX, y + offsetY, childWidth, childHeight);
  }

  /** 四辺を同じ幅だけ内側に縮めた四角形。 */
  public Rect inset(double amount) {
    return new Rect(
        x + amount, y + amount, Math.max(width - amount * 2, 0), Math.max(height - amount * 2, 0));
  }

  public Rect withHeight(double newHeight) {
    return new Rect(x, y, width, newHeight);
  }
}
