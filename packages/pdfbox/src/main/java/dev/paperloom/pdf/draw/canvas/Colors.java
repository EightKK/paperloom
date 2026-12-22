package dev.paperloom.pdf.draw.canvas;

/**
 * 帳票定義の色（#RRGGBB）を、PDF の RGB（0〜1）にする。
 */
final class Colors {

  private Colors() {}

  static float[] rgb(String color) {
    if (color == null || !color.matches("#[0-9A-Fa-f]{6}")) {
      throw new IllegalArgumentException("色は #RRGGBB の形で指定してください: " + color);
    }
    int value = Integer.parseInt(color.substring(1), 16);
    return new float[] {
      ((value >> 16) & 0xFF) / 255f, ((value >> 8) & 0xFF) / 255f, (value & 0xFF) / 255f
    };
  }
}
