package dev.paperloom.pdf.draw.barcode;

import dev.paperloom.pdf.barcode.Barcode;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;

/**
 * バーコードの図柄（モジュール）を枠に描く。1次元バーコード・段を重ねたバーコード・4状態のバーコードは枠いっぱいに
 * 引き伸ばし、2次元バーコードは正方形のモジュールで枠の中央に収める。続くバーは1つの四角形にまとめる。
 */
final class BarcodeSymbols {

  /** バーの幅とバーの間の幅（bwip-js と同じ比。単位はポイント）。 */
  private static final double FOUR_STATE_BAR = 1.44;
  private static final double FOUR_STATE_GAP = 1.872;

  private BarcodeSymbols() {}

  /** 1次元バーコード。モジュールの幅を枠の幅に合わせ、続くバーは1つの四角形にまとめる。 */
  static void drawLinear(boolean[] modules, Rect rect, String color, Canvas canvas) {
    double moduleWidth = rect.width() / modules.length;
    int start = 0;
    while (start < modules.length) {
      if (!modules[start]) {
        start++;
        continue;
      }
      int end = start;
      while (end < modules.length && modules[end]) {
        end++;
      }
      canvas.fillRect(new Rect(rect.x() + start * moduleWidth, rect.y(), (end - start) * moduleWidth, rect.height()), color);
      start = end;
    }
  }

  /**
   * ベアラーバー付きの1次元バーコード（ITF-14）。bwip-js の図柄を枠に引き伸ばしたものと同じく、
   * 枠の太さは左右がモジュール4つ分、上下が高さの 4/36。
   */
  static void drawBearer(Barcode barcode, Rect rect, String color, Canvas canvas) {
    int width = barcode.modules()[0].length;
    double sideMm = rect.width() * Barcode.BEARER_WIDTH / width;
    double edgeMm = rect.height() * Barcode.BEARER_WIDTH / Barcode.BEARER_HEIGHT_UNITS;
    canvas.fillRect(new Rect(rect.x(), rect.y(), rect.width(), edgeMm), color);
    canvas.fillRect(new Rect(rect.x(), rect.bottom() - edgeMm, rect.width(), edgeMm), color);
    canvas.fillRect(new Rect(rect.x(), rect.y(), sideMm, rect.height()), color);
    canvas.fillRect(new Rect(rect.right() - sideMm, rect.y(), sideMm, rect.height()), color);
    drawLinear(barcode.modules()[0], new Rect(rect.x(), rect.y() + edgeMm, rect.width(), rect.height() - edgeMm * 2), color, canvas);
  }

  /** 段を重ねたバーコード（PDF417）。行×列のモジュールを枠いっぱいに引き伸ばす。 */
  static void drawStacked(Barcode barcode, Rect rect, String color, Canvas canvas) {
    boolean[][] modules = barcode.modules();
    double rowHeight = rect.height() / modules.length;
    for (int row = 0; row < modules.length; row++) {
      Rect line = new Rect(rect.x(), rect.y() + row * rowHeight, rect.width(), rowHeight);
      drawLinear(modules[row], line, color, canvas);
    }
  }

  /** 4状態のバーコード（カスタマバーコード）。バーの幅と間隔、上下の位置を枠に合わせて引き伸ばす。 */
  static void drawFourState(Barcode barcode, Rect rect, String color, Canvas canvas) {
    Barcode.FourState[] states = barcode.states();
    double total = states.length * FOUR_STATE_BAR + (states.length - 1) * FOUR_STATE_GAP;
    double scale = rect.width() / total;
    double unit = rect.height() / 8;
    for (int index = 0; index < states.length; index++) {
      Barcode.FourState state = states[index];
      double x = rect.x() + index * (FOUR_STATE_BAR + FOUR_STATE_GAP) * scale;
      canvas.fillRect(
          new Rect(x, rect.y() + state.top() * unit, FOUR_STATE_BAR * scale, (state.bottom() - state.top()) * unit),
          color);
    }
  }

  /** 2次元バーコード。正方形のモジュールで、枠の中央に収める。 */
  static void drawMatrix(Barcode barcode, Rect rect, String color, Canvas canvas) {
    boolean[][] modules = barcode.modules();
    int rows = modules.length;
    int columns = modules[0].length;
    double module = Math.min(rect.width() / columns, rect.height() / rows);
    double left = rect.x() + (rect.width() - module * columns) / 2;
    double top = rect.y() + (rect.height() - module * rows) / 2;
    for (int row = 0; row < rows; row++) {
      int start = 0;
      while (start < columns) {
        if (!modules[row][start]) {
          start++;
          continue;
        }
        int end = start;
        while (end < columns && modules[row][end]) {
          end++;
        }
        canvas.fillRect(new Rect(left + start * module, top + row * module, (end - start) * module, module), color);
        start = end;
      }
    }
  }
}
