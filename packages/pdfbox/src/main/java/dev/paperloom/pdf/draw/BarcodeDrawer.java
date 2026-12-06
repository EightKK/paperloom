package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.barcode.Barcode;
import dev.paperloom.pdf.barcode.BarcodeException;
import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.ScalarValues;
import dev.paperloom.pdf.values.ValueResolver;

/**
 * バーコードを描く。
 * 1次元バーコードは枠いっぱいに引き伸ばし、2次元バーコードは縦横の比を保って中央に置く。
 * moduleMm があれば、引き伸ばさずにモジュールの幅をその長さにして、枠の中央に置く。
 */
final class BarcodeDrawer {

  /** 値の文字（showText）の行の高さと、文字の間に足す間隔（文字の大きさに対する倍率）。 */
  private static final double TEXT_LINE_HEIGHT = 1.1;
  private static final double TEXT_LETTER_SPACING_EM = 0.05;
  private static final String DEFAULT_COLOR = "#000000";

  private BarcodeDrawer() {}

  static boolean isTwoDimensional(String symbology) {
    return Barcodes.isTwoDimensional(symbology);
  }

  /** barcode 部品。値はバーコードにそのまま使う（表示用の書式は当てない）。 */
  static void drawComponent(JsonObject component, Rect rect, DrawContext context) {
    draw(component, valueOf(component, context), rect, context);
  }

  /**
   * @param spec symbology・showText・textFontPt・errorCorrection・color を持つ指定
   */
  static void draw(JsonObject spec, String value, Rect rect, DrawContext context) {
    String symbology = spec.string("symbology");
    Barcode barcode;
    try {
      barcode = Barcodes.encode(symbology, value, spec.string("errorCorrection", Defaults.QR_ERROR_CORRECTION));
    } catch (BarcodeException error) {
      Placeholder.draw(rect, "バーコードにできない値です（" + error.getMessage() + "）", context);
      return;
    }
    String color = spec.string("color", DEFAULT_COLOR);
    Rect symbol = rect;
    if (spec.has("moduleMm") && barcode.kind() != Barcode.Kind.FOUR_STATE) {
      symbol = moduleArea(barcode, spec.number("moduleMm"), rect);
      if (symbol == null) {
        Placeholder.draw(rect, overflowMessage(barcode, spec.number("moduleMm"), rect), context);
        return;
      }
    }
    switch (barcode.kind()) {
      case MATRIX -> {
        drawMatrix(barcode, symbol, color, context.canvas());
        return;
      }
      case STACKED -> {
        drawStacked(barcode, symbol, color, context.canvas());
        return;
      }
      case FOUR_STATE -> {
        drawFourState(barcode, rect, color, context.canvas());
        return;
      }
      default -> {
        // 1次元バーコード。値の文字を添えてから描く。
      }
    }
    Rect bars = rect;
    if (spec.bool("showText", false) && Barcodes.supportsHumanReadableText(symbology)) {
      TextStyle style =
          new TextStyle(
              context.font(),
              false,
              spec.number("textFontPt", Defaults.BARCODE_TEXT_FONT_PT),
              TEXT_LINE_HEIGHT,
              TEXT_LETTER_SPACING_EM);
      TextBlock text =
          TextBlock.layout(value, style, context.fonts(), Units.mmToPx(rect.width()), false, "center");
      double textHeight = Units.pxToMm(text.heightPx());
      bars = rect.withHeight(Math.max(rect.height() - textHeight, 0));
      context.canvas().save();
      context.canvas().clip(rect);
      TextPainter.paint(context, text, rect.x(), bars.bottom(), 0, DEFAULT_COLOR);
      context.canvas().restore();
    }
    // 値の文字は枠の幅で中央に置き、バーは moduleMm の幅（指定がなければ枠の幅）で中央に置く。
    bars = new Rect(symbol.x(), bars.y(), symbol.width(), bars.height());
    if (barcode.kind() == Barcode.Kind.BEARER) {
      drawBearer(barcode, bars, color, context.canvas());
    } else {
      drawLinear(barcode.modules()[0], bars, color, context.canvas());
    }
  }

  /** moduleMm の大きさを比べるときの許容差（mm）。小数の誤差で収まる大きさを収まらないとしないため。 */
  private static final double FIT_TOLERANCE_MM = 1e-6;

  /**
   * moduleMm で描くときのバーコードの領域（枠の中央）。1次元バーコードと PDF417 は幅だけを決め、高さは枠に合わせる。
   * 枠に収まらないときは null（core と同じく描かずに知らせる）。
   */
  private static Rect moduleArea(Barcode barcode, double moduleMm, Rect rect) {
    double width = barcode.widthModules() * moduleMm;
    double height = barcode.isMatrix() ? barcode.heightModules() * moduleMm : rect.height();
    if (width > rect.width() + FIT_TOLERANCE_MM || height > rect.height() + FIT_TOLERANCE_MM) {
      return null;
    }
    return new Rect(rect.x() + (rect.width() - width) / 2, rect.y() + (rect.height() - height) / 2, width, height);
  }

  private static String overflowMessage(Barcode barcode, double moduleMm, Rect rect) {
    // 幅は core（Vue の barcode-module.ts）の toFixed(1) と同じ丸め方にする。String.format の %.1f は、
    // 既定のロケールの小数点（ドイツ語なら 12,5）を使い、丸め方も違う。
    return "moduleMm " + ScalarValues.toJsString(moduleMm) + " mm では枠に収まりません（必要な幅 "
        + ScalarValues.toFixed(barcode.widthModules() * moduleMm, 1) + "mm、枠の幅 " + ScalarValues.toFixed(rect.width(), 1) + "mm）";
  }

  private static String valueOf(JsonObject component, DrawContext context) {
    if (component.has("text")) {
      return component.string("text");
    }
    Object value = component.has("field") ? ValueResolver.resolve(component.string("field"), context.scope()) : null;
    return value == null ? "" : ScalarValues.toJsString(value);
  }

  /** 1次元バーコード。モジュールの幅を枠の幅に合わせ、続くバーは1つの四角形にまとめる。 */
  private static void drawLinear(boolean[] modules, Rect rect, String color, Canvas canvas) {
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
  private static void drawBearer(Barcode barcode, Rect rect, String color, Canvas canvas) {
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
  private static void drawStacked(Barcode barcode, Rect rect, String color, Canvas canvas) {
    boolean[][] modules = barcode.modules();
    double rowHeight = rect.height() / modules.length;
    for (int row = 0; row < modules.length; row++) {
      Rect line = new Rect(rect.x(), rect.y() + row * rowHeight, rect.width(), rowHeight);
      drawLinear(modules[row], line, color, canvas);
    }
  }

  /** バーの幅とバーの間の幅（bwip-js と同じ比。単位はポイント）。 */
  private static final double FOUR_STATE_BAR = 1.44;
  private static final double FOUR_STATE_GAP = 1.872;

  /** 4状態のバーコード（カスタマバーコード）。バーの幅と間隔、上下の位置を枠に合わせて引き伸ばす。 */
  private static void drawFourState(Barcode barcode, Rect rect, String color, Canvas canvas) {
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
  private static void drawMatrix(Barcode barcode, Rect rect, String color, Canvas canvas) {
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
