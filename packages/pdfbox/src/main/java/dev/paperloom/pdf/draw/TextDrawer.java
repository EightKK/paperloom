package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextFitter;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.ValueFormatter;
import dev.paperloom.pdf.values.ValueResolver;

/**
 * text 部品を描く。fit（wrap・clip・shrink）・揃え・桁枠（cells）を扱う。
 */
final class TextDrawer {

  private TextDrawer() {}

  static void draw(JsonObject text, Rect rect, DrawContext context) {
    Canvas canvas = context.canvas();
    if (text.has("backgroundColor")) {
      canvas.fillRect(rect, text.string("backgroundColor"));
    }
    if ("vertical".equals(text.string("writingMode", Defaults.WRITING_MODE))) {
      VerticalTextDrawer.draw(text, rect, context);
      return;
    }
    if (text.has("cells")) {
      CellsDrawer.draw(text, contentOf(text, context), styleOf(text, context), rect, context);
      return;
    }
    TextBlock block = layout(text, rect, context);
    double offsetPx = verticalOffsetPx(text.string("verticalAlign", Defaults.VERTICAL_ALIGN), rect.height(), block);
    canvas.save();
    canvas.clip(rect);
    TextPainter.paint(context, block, rect.x(), rect.y(), offsetPx, text.string("color", Defaults.TEXT_COLOR));
    canvas.restore();
  }

  /**
   * 文字の枠の中に並べる。fit が wrap なら折り返し、clip は1行で切り、shrink は1行のまま縮める。
   * wrapShrink は折り返したうえで、枠に収まるまで縮める。
   */
  static TextBlock layout(JsonObject text, Rect rect, DrawContext context) {
    String content = contentOf(text, context);
    TextStyle style = styleOf(text, context);
    String align = text.string("align", Defaults.HORIZONTAL_ALIGN);
    double widthPx = Units.mmToPx(rect.width());
    return switch (text.string("fit", Defaults.TEXT_FIT)) {
      case "shrink" ->
          TextFitter.shrink(
              content,
              style,
              text.number("minFontPt", Defaults.SHRINK_MIN_FONT_PT),
              context.fonts(),
              widthPx,
              Units.mmToPx(rect.height()),
              align);
      case "wrapShrink" ->
          TextFitter.shrink(
              size -> TextBlock.layout(content, size, context.fonts(), widthPx, true, align),
              style,
              text.number("minFontPt", Defaults.SHRINK_MIN_FONT_PT),
              widthPx,
              Units.mmToPx(rect.height()));
      case "clip" -> TextBlock.layout(content, style, context.fonts(), widthPx, false, align);
      default -> TextBlock.layout(content, style, context.fonts(), widthPx, true, align);
    };
  }

  /** 幅を決めたときの、文字の高さ（mm）。stack・row の中で高さを決めない文字に使う。 */
  static double contentHeightMm(JsonObject text, double widthMm, DrawContext context) {
    TextStyle style = styleOf(text, context);
    String content = contentOf(text, context);
    String fit = text.string("fit", Defaults.TEXT_FIT);
    // 高さを決めない文字は、wrapShrink も折り返すだけ（縮める枠がないので、ブラウザでも最大の大きさになる）。
    boolean wrap = ("wrap".equals(fit) || "wrapShrink".equals(fit)) && !text.has("cells");
    TextBlock block =
        TextBlock.layout(content, style, context.fonts(), Units.mmToPx(widthMm), wrap, "left");
    return Units.pxToMm(block.heightPx());
  }

  /** 折り返さないときの幅（mm）。row の中で幅を決めない文字に使う。 */
  static double maxContentWidthMm(JsonObject text, DrawContext context) {
    if (text.has("widthMm")) {
      return text.number("widthMm");
    }
    return Units.pxToMm(
        TextBlock.maxContentWidthPx(contentOf(text, context), styleOf(text, context), context.fonts()));
  }

  /** 表示する文字。固定の文言には書式や前後の文言を付けない。 */
  static String contentOf(JsonObject text, DrawContext context) {
    if (text.has("text")) {
      return text.string("text");
    }
    if (!text.has("field")) {
      return "";
    }
    Object value = ValueResolver.resolve(text.string("field"), context.scope());
    return ValueFormatter.format(value, text, context.formats());
  }

  static TextStyle styleOf(JsonObject text, DrawContext context) {
    return new TextStyle(
        context.fontOf(text),
        text.bool("bold", false),
        text.number("fontPt", Defaults.FONT_PT),
        text.number("lineHeight", Defaults.LINE_HEIGHT),
        0);
  }

  /**
   * 縦の揃え（枠の上端からの px）。枠より高い文字は、中央揃えなら上下に、下揃えなら上にはみ出す
   * （はみ出しは枠で切る）。
   */
  static double verticalOffsetPx(String verticalAlign, double boxHeightMm, TextBlock block) {
    double free = LineMetrics.toLayoutUnit(Units.mmToPx(boxHeightMm)) - block.heightPx();
    return switch (verticalAlign) {
      case "middle" -> Math.floor(free * 64 / 2) / 64;
      case "bottom" -> free;
      default -> 0;
    };
  }
}
