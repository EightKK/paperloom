package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.barcode.BarcodeDrawer;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.image.ImageDrawer;
import dev.paperloom.pdf.draw.layout.FlexLayout;
import dev.paperloom.pdf.draw.table.FixedTableDrawer;
import dev.paperloom.pdf.draw.table.FlowTable;
import dev.paperloom.pdf.draw.text.TextDrawer;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.Conditions;
import java.util.List;

/**
 * 部品を種類ごとの描き方に振り分ける。
 * 描く順は帳票定義の並び順で、後の部品が上に重なる。
 *
 * <p>部品と一緒に、帳票定義の中の場所（path。{@link ComponentPaths}）を渡していく。描けなかった部品を知らせるときに使う。
 */
public final class ComponentDrawer {

  private ComponentDrawer() {}

  /**
   * box の中に座標で置いた部品を描く。表示の条件（when）を満たさなければ描かない。
   *
   * @param path 部品の場所（/body/children/0 など）
   */
  public static void drawInBox(JsonObject component, String path, Rect parent, DrawContext context) {
    if (!Conditions.isVisible(component, context.scope())) {
      context.trace().hidden(component, path);
      return;
    }
    switch (component.string("type")) {
      case "line" -> {
        context.trace().component(component, path, lineArea(component, parent));
        ShapeDrawer.line(component, parent, context.canvas());
      }
      case "fixedTable" -> FixedTableDrawer.draw(component, path, parent, context);
      default ->
          draw(
              component,
              path,
              parent.child(
                  component.number("xMm", 0),
                  component.number("yMm", 0),
                  component.number("widthMm", parent.width()),
                  component.number("heightMm", parent.height())),
              context);
    }
  }

  /** 線の座標の範囲（太さは含まない）。 */
  private static Rect lineArea(JsonObject line, Rect parent) {
    double x = line.number("xMm");
    double y = line.number("yMm");
    double toX = line.number("toXMm");
    double toY = line.number("toYMm");
    return parent.child(Math.min(x, toX), Math.min(y, toY), Math.abs(toX - x), Math.abs(toY - y));
  }

  /**
   * 位置と大きさを決めた部品を描く。回す部品（rotateDeg）は、枠の中央を中心に回して描く。
   * 大きさの決まった帳票では、枠が描ける領域からはみ出していないかも確かめる（{@link PageBounds}）。
   *
   * @param path 部品の場所（/body/children/0 など）
   */
  public static void draw(JsonObject component, String path, Rect rect, DrawContext context) {
    // 透明な本体の枠は用紙いっぱいでも、補正で欠ける印字内容がない。子は個別に調べる。
    if (!ComponentPaths.BODY.equals(path) || component.has("stroke") || component.has("fill")) {
      context.checkPageBounds(path, rect);
    }
    context.trace().component(component, path, rect);
    int rotation = (int) component.number("rotateDeg", Defaults.ROTATE_DEG);
    if (rotation == 0) {
      drawUnrotated(component, path, rect, context);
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
    drawUnrotated(component, path, content, context);
    canvas.restore();
  }

  private static void drawUnrotated(JsonObject component, String path, Rect rect, DrawContext context) {
    switch (component.string("type")) {
      case "box" -> drawBox(component, path, rect, context);
      case "stack" -> drawPlaced(component, FlexLayout.stack(component, rect, context), path, context);
      case "row" -> {
        List<FlexLayout.Placed> children = FlexLayout.row(component, rect, context);
        double right = children.stream().mapToDouble(placed -> placed.rect().right()).max().orElse(rect.x());
        context.trace().rowOverflow(right - rect.x(), rect.width());
        drawPlaced(component, children, path, context);
      }
      case "text" -> TextDrawer.draw(component, path, rect, context);
      case "rect" -> ShapeDrawer.rect(component, rect, context.canvas());
      case "rule" -> ShapeDrawer.rule(component, rect, context.canvas());
      case "image" -> ImageDrawer.draw(component, path, rect, context);
      case "barcode" -> BarcodeDrawer.drawComponent(component, path, rect, context);
      case "table" -> {
        FlowTable table = FlexLayout.tableOf(component, rect.width(), context);
        table.draw(context, path, table.wholeRows(), rect.x(), rect.y());
      }
      case "spacer" -> {
        // 空白。何も描かない。
      }
      default ->
          // 検証（layout.not_allowed_here）を止めて描いたときだけ来る。検証と同じ code で知らせる。
          Placeholder.draw(
              rect,
              Issue.error(
                  "layout.not_allowed_here", path, component.string("type") + " は描けません（flow の帳票で使う部品）"),
              context);
    }
  }

  /** stack・row の子を、決めた位置に描く。 */
  private static void drawPlaced(
      JsonObject container, List<FlexLayout.Placed> children, String path, DrawContext context) {
    context.trace().hiddenChildren(container, path);
    for (FlexLayout.Placed placed : children) {
      draw(placed.component(), ComponentPaths.child(path, placed.index()), placed.rect(), context);
    }
  }

  private static void drawBox(JsonObject box, String path, Rect rect, DrawContext context) {
    ShapeDrawer.boxFill(box, rect, context.canvas());
    List<JsonObject> children = box.objects("children");
    for (int index = 0; index < children.size(); index++) {
      drawInBox(children.get(index), ComponentPaths.child(path, index), rect, context);
    }
    ShapeDrawer.boxStroke(box, rect, context.canvas());
  }
}
