package dev.paperloom.pdf.draw.barcode;

import dev.paperloom.pdf.barcode.Barcode;
import dev.paperloom.pdf.barcode.BarcodeException;
import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.Placeholder;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.text.TextPainter;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.ComponentText;
import dev.paperloom.pdf.values.ScalarValues;

/**
 * バーコードを描く。
 * 1次元バーコードは枠いっぱいに引き伸ばし、2次元バーコードは縦横の比を保って中央に置く。
 * moduleMm があれば、引き伸ばさずにモジュールの幅をその長さにして、枠の中央に置く。
 *
 * <p>ここでは図柄を置く枠と値の文字を決め、図柄（モジュール）は {@link BarcodeSymbols} が描く。
 */
public final class BarcodeDrawer {

  /** 値の文字（showText）の行の高さと、文字の間に足す間隔（文字の大きさに対する倍率）。 */
  private static final double TEXT_LINE_HEIGHT = 1.1;
  private static final double TEXT_LETTER_SPACING_EM = 0.05;
  /** バーと値の文字の間（mm）。行の高さだけでは、書体によって文字がバーに接する（paperloom.css と同じ値）。 */
  private static final double TEXT_GAP_MM = 0.5;
  private static final String DEFAULT_COLOR = "#000000";
  /** 描けないときに知らせる code（ブラウザの BarcodeNode.vue と同じ）。 */
  private static final String INVALID = "render.barcode_invalid";

  private BarcodeDrawer() {}

  /** barcode 部品。値はバーコードにそのまま使う（表示用の書式は当てない）。 */
  public static void drawComponent(JsonObject component, String path, Rect rect, DrawContext context) {
    draw(component, ComponentText.unformattedTextOf(component, context.scope()), path, rect, context);
  }

  /**
   * @param spec symbology・showText・textFontPt・errorCorrection・color を持つ指定
   * @param path 描けないときに知らせる場所（barcode 部品、表の列）
   */
  public static void draw(JsonObject spec, String value, String path, Rect rect, DrawContext context) {
    String symbology = spec.string("symbology");
    Barcode barcode;
    try {
      barcode = Barcodes.encode(symbology, value, spec.string("errorCorrection", Defaults.QR_ERROR_CORRECTION));
    } catch (BarcodeException error) {
      Placeholder.draw(rect, Issue.error(INVALID, path, problemOf(value, error)), context);
      return;
    }
    String color = spec.string("color", DEFAULT_COLOR);
    Rect symbol = rect;
    if (spec.has("moduleMm") && barcode.kind() != Barcode.Kind.FOUR_STATE) {
      symbol = moduleArea(barcode, spec.number("moduleMm"), rect);
      if (symbol == null) {
        Placeholder.draw(rect, Issue.error(INVALID, path, overflowMessage(barcode, spec.number("moduleMm"), rect)), context);
        return;
      }
    }
    context.trace().encodedValue(value);
    // ラベルプリンタ向けに描くときは、図柄の位置をドットの格子に揃える（Canvas#alignToDots）。
    symbol = context.canvas().alignToDots(symbol);
    switch (barcode.kind()) {
      case MATRIX -> {
        BarcodeSymbols.drawMatrix(barcode, symbol, color, context.canvas());
        return;
      }
      case STACKED -> {
        BarcodeSymbols.drawStacked(barcode, symbol, color, context.canvas());
        return;
      }
      case FOUR_STATE -> {
        BarcodeSymbols.drawFourState(barcode, rect, color, context.canvas());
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
      double textTop = Math.max(rect.height() - textHeight, 0);
      bars = rect.withHeight(Math.max(textTop - TEXT_GAP_MM, 0));
      context.canvas().save();
      context.canvas().clip(rect);
      TextPainter.paint(context, path, text, rect.x(), rect.y() + textTop, 0, DEFAULT_COLOR);
      context.canvas().restore();
    }
    // 値の文字は枠の幅で中央に置き、バーは moduleMm の幅（指定がなければ枠の幅）で中央に置く。
    bars = context.canvas().alignToDots(new Rect(symbol.x(), bars.y(), symbol.width(), bars.height()));
    if (barcode.kind() == Barcode.Kind.BEARER) {
      BarcodeSymbols.drawBearer(barcode, bars, color, context.canvas());
    } else {
      BarcodeSymbols.drawLinear(barcode.modules()[0], bars, color, context.canvas());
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

  /** バーコードにできない理由。core の renderBarcode と同じく、空の値だけは理由をそのまま使う。 */
  private static String problemOf(String value, BarcodeException error) {
    return value.isEmpty() ? error.getMessage() : "バーコードにできない値です（" + error.getMessage() + "）";
  }

  private static String overflowMessage(Barcode barcode, double moduleMm, Rect rect) {
    // 幅は core（Vue の barcode-module.ts）の toFixed(1) と同じ丸め方にする。String.format の %.1f は、
    // 既定のロケールの小数点（ドイツ語なら 12,5）を使い、丸め方も違う。
    return "moduleMm " + ScalarValues.toJsString(moduleMm) + " mm では枠に収まりません（必要な幅 "
        + ScalarValues.toFixed(barcode.widthModules() * moduleMm, 1) + "mm、枠の幅 " + ScalarValues.toFixed(rect.width(), 1) + "mm）";
  }
}
