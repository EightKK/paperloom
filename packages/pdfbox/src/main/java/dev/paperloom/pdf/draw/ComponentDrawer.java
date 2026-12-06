package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.values.Conditions;

/**
 * 部品を種類ごとの描き方に振り分ける。
 * 描く順は帳票定義の並び順で、後の部品が上に重なる。
 */
public final class ComponentDrawer {

  private ComponentDrawer() {}

  /** box の中に座標で置いた部品を描く。表示の条件（when）を満たさなければ描かない。 */
  public static void drawInBox(JsonObject component, Rect parent, DrawContext context) {
    if (!Conditions.isVisible(component, context.scope())) {
      return;
    }
    switch (component.string("type")) {
      case "line" -> ShapeDrawer.line(component, parent, context.canvas());
      case "fixedTable" -> FixedTableDrawer.draw(component, parent, context);
      default ->
          draw(
              component,
              parent.child(
                  component.number("xMm", 0),
                  component.number("yMm", 0),
                  component.number("widthMm", parent.width()),
                  component.number("heightMm", parent.height())),
              context);
    }
  }

  /** 位置と大きさを決めた部品を描く。回す部品（rotateDeg）は、枠の中央を中心に回して描く。 */
  public static void draw(JsonObject component, Rect rect, DrawContext context) {
    int rotation = (int) component.number("rotateDeg", Defaults.ROTATE_DEG);
    if (rotation == 0) {
      drawUnrotated(component, rect, context);
      return;
    }
    // 枠は回した後の用紙の上の枠。中身は 90・270 度なら幅と高さを入れ替えた枠に描き、中央で回す。
    boolean sideways = rotation == 90 || rotation == 270;
    double width = sideways ? rect.height() : rect.width();
    double height = sideways ? rect.width() : rect.height();
    double centerX = rect.x() + rect.width() / 2;
    double centerY = rect.y() + rect.height() / 2;
    Rect content = new Rect(centerX - width / 2, centerY - height / 2, width, height);
    Canvas canvas = context.canvas();
    canvas.save();
    canvas.rotate(centerX, centerY, rotation);
    drawUnrotated(component, content, context);
    canvas.restore();
  }

  private static void drawUnrotated(JsonObject component, Rect rect, DrawContext context) {
    switch (component.string("type")) {
      case "box" -> drawBox(component, rect, context);
      case "stack" -> FlexLayout.stack(component, rect, context).forEach(placed -> draw(placed.component(), placed.rect(), context));
      case "row" -> FlexLayout.row(component, rect, context).forEach(placed -> draw(placed.component(), placed.rect(), context));
      case "text" -> TextDrawer.draw(component, rect, context);
      case "rect" -> ShapeDrawer.rect(component, rect, context.canvas());
      case "rule" -> ShapeDrawer.rule(component, rect, context.canvas());
      case "image" -> ImageDrawer.draw(component, rect, context);
      case "barcode" -> BarcodeDrawer.drawComponent(component, rect, context);
      case "table" -> {
        FlowTable table = FlexLayout.tableOf(component, rect.width(), context);
        table.draw(context, 0, table.rowCount(), rect.x(), rect.y());
      }
      case "spacer" -> {
        // 空白。何も描かない。
      }
      default ->
          Placeholder.draw(rect, component.string("type") + " は描けません（flow の帳票で使う部品）", context);
    }
  }

  private static void drawBox(JsonObject box, Rect rect, DrawContext context) {
    ShapeDrawer.boxFill(box, rect, context.canvas());
    for (JsonObject child : box.objects("children")) {
      drawInBox(child, rect, context);
    }
    ShapeDrawer.boxStroke(box, rect, context.canvas());
  }
}
