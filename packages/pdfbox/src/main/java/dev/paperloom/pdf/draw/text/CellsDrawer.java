package dev.paperloom.pdf.draw.text;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.TextBlock;
import dev.paperloom.pdf.text.TextStyle;
import dev.paperloom.pdf.text.Units;
import java.util.ArrayList;
import java.util.List;

/**
 * 桁枠（text の cells）。1文字ずつ同じ幅の枠に入れ、枠の中央に置く。
 */
final class CellsDrawer {

  private CellsDrawer() {}

  static void draw(JsonObject text, String path, String content, TextStyle style, Rect rect, DrawContext context) {
    JsonObject cells = text.object("cells");
    int count = cells.integer("count", 1);
    double cellWidth = rect.width() / count;
    List<String> characters = cellCharacters(content, count, cells.string("align", Defaults.HORIZONTAL_ALIGN));
    TextBlock whole = TextBlock.layout(content, style, context.fonts(), Units.mmToPx(rect.width()), false, "left");
    context.trace().text(content, whole);
    context.trace().cellsOverflow(Units.mmToPx(cellWidth * characters.size()), whole, rect);
    String color = text.string("color", Defaults.TEXT_COLOR);
    Canvas canvas = context.canvas();
    canvas.save();
    canvas.clip(rect);
    for (int index = 0; index < characters.size(); index++) {
      String character = characters.get(index);
      if (character.isEmpty()) {
        continue;
      }
      TextBlock block =
          TextBlock.layout(character, style, context.fonts(), Units.mmToPx(cellWidth), false, "center");
      double offsetPx = TextDrawer.verticalOffsetPx(text.string("verticalAlign", Defaults.VERTICAL_ALIGN), rect.height(), block);
      TextPainter.paint(context, path, block, rect.x() + cellWidth * index, rect.y(), offsetPx, color);
    }
    canvas.restore();
    if (cells.has("lineMm")) {
      drawLines(rect, count, cells.number("lineMm"), cells.string("lineColor", Defaults.LINE_COLOR), canvas);
    }
  }

  /** 枠に入れる文字の並び。枠より文字が少ないときは align の側から詰め、残りを空にする。 */
  static List<String> cellCharacters(String content, int count, String align) {
    List<String> characters = new ArrayList<>();
    content.codePoints().forEach(codePoint -> characters.add(Character.toString(codePoint)));
    int blanks = Math.max(count - characters.size(), 0);
    for (int index = 0; index < blanks; index++) {
      if ("right".equals(align)) {
        characters.add(0, "");
      } else {
        characters.add("");
      }
    }
    return characters;
  }

  /** 外枠と区切り線。線の中心は外枠の内側（太さの半分）を通る。 */
  private static void drawLines(Rect rect, int count, double lineMm, String color, Canvas canvas) {
    canvas.roundRect(rect.inset(lineMm / 2), 0, null, color, lineMm);
    for (int index = 1; index < count; index++) {
      double x = rect.x() + rect.width() / count * index;
      canvas.line(x, rect.y(), x, rect.bottom(), lineMm, color, new double[0], Canvas.CAP_BUTT);
    }
  }
}
