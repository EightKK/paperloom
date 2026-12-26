package dev.paperloom.pdf.draw.text;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextFitter;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.ComponentText;

/**
 * text 部品を描く。fit（wrap・clip・shrink）・揃え・桁枠（cells）を扱う。
 */
public final class TextDrawer {

  private TextDrawer() {}

  /** @param path 部品の場所（描けない文字があるときに知らせる） */
  public static void draw(JsonObject text, String path, Rect rect, DrawContext context) {
    Canvas canvas = context.canvas();
    if (text.has("backgroundColor")) {
      canvas.fillRect(rect, text.string("backgroundColor"));
    }
    if ("vertical".equals(text.string("writingMode", Defaults.WRITING_MODE))) {
      VerticalTextDrawer.draw(text, path, rect, context);
      return;
    }
    if (text.has("cells")) {
      CellsDrawer.draw(text, path, contentOf(text, context), styleOf(text, context), rect, context);
      return;
    }
    TextBlock block = layout(text, rect, context);
    context.trace().text(contentOf(text, context), block);
    if (checksOverflow(text)) {
      context.trace().textOverflow(block, Units.mmToPx(rect.width()), Units.mmToPx(rect.height()), false);
    } else if (shrinksInAutoHeight(text)) {
      context.trace().textWidthOverflow(block, Units.mmToPx(rect.width()));
    }
    double offsetPx = verticalOffsetPx(text.string("verticalAlign", Defaults.VERTICAL_ALIGN), rect.height(), block);
    canvas.save();
    canvas.clip(rect);
    TextPainter.paint(context, path, block, rect.x(), rect.y(), offsetPx, text.string("color", Defaults.TEXT_COLOR));
    canvas.restore();
  }

  /**
   * 文字の枠の中に並べる。fit が wrap なら折り返し、clip は1行で切り、shrink は1行のまま縮める。
   * wrapShrink は折り返したうえで、枠に収まるまで縮める。
   */
  static TextBlock layout(JsonObject text, Rect rect, DrawContext context) {
    String content = contentOf(text, context);
    String align = text.string("align", Defaults.HORIZONTAL_ALIGN);
    double widthPx = Units.mmToPx(rect.width());
    return TextFitter.fit(
        text.string("fit", Defaults.TEXT_FIT),
        (size, wrap) -> TextBlock.layout(content, size, context.fonts(), widthPx, wrap, align),
        styleOf(text, context),
        text.number("minFontPt", Defaults.SHRINK_MIN_FONT_PT),
        widthPx,
        Units.mmToPx(rect.height()));
  }

  /** 幅を決めたときの、文字の高さ（mm）。stack・row の中で高さを決めない文字に使う。 */
  public static double contentHeightMm(JsonObject text, double widthMm, DrawContext context) {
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
  public static double maxContentWidthMm(JsonObject text, DrawContext context) {
    if (text.has("widthMm")) {
      return text.number("widthMm");
    }
    return Units.pxToMm(
        TextBlock.maxContentWidthPx(contentOf(text, context), styleOf(text, context), context.fonts()));
  }

  /** 表示する文字。固定の文言には書式や前後の文言を付けない。 */
  static String contentOf(JsonObject text, DrawContext context) {
    return ComponentText.textOf(text, context.scope(), context.formats());
  }

  /**
   * はみ出しを測る文字か。高さの決まった枠でだけ測る（決まらない枠は文字に合わせて伸びる）。clip は切ることを
   * 選んでいるので測らない。ブラウザの描画の診断（TextNode.vue）と同じ条件。
   */
  static boolean checksOverflow(JsonObject text) {
    return text.has("heightMm") && !"clip".equals(text.string("fit", Defaults.TEXT_FIT));
  }

  /**
   * 高さを決めない shrink の文字か。1行のままなので、縮小の下限でも幅に収まらないと切れる。ブラウザの描画の診断
   * （TextNode.vue の overflow-width）と同じ条件。
   */
  private static boolean shrinksInAutoHeight(JsonObject text) {
    return !text.has("heightMm") && "shrink".equals(text.string("fit", Defaults.TEXT_FIT));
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
   * 行の並びの揃え（verticalAlign）。枠の始まり（横書きは上端、縦書きは右端）から、行を並べ始める位置までの距離（px）。
   * 枠より大きい文字は、中央揃えなら両側に、下揃え（縦書きは左寄せ）なら始まりの側にはみ出す（はみ出しは枠で切る）。
   *
   * @param boxExtentMm 行が並ぶ向きの枠の長さ（横書きは高さ、縦書きは幅）
   */
  public static double verticalOffsetPx(String verticalAlign, double boxExtentMm, TextBlock block) {
    return verticalOffsetPx(verticalAlign, LineMetrics.mmToLayoutUnit(boxExtentMm) - block.heightPx());
  }

  /** @param free 枠の高さから中身の高さを引いた、余りの高さ（px） */
  public static double verticalOffsetPx(String verticalAlign, double free) {
    return switch (verticalAlign) {
      case "middle" -> Math.floor(free * LineMetrics.LAYOUT_UNITS_PER_PX / 2) / LineMetrics.LAYOUT_UNITS_PER_PX;
      case "bottom" -> free;
      default -> 0;
    };
  }
}
