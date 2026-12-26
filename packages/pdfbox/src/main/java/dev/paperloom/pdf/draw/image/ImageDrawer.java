package dev.paperloom.pdf.draw.image;

import dev.paperloom.pdf.definition.AssetPaths;
import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.MissingGlyphs;
import dev.paperloom.pdf.draw.Placeholder;
import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.trace.TraceEntry;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.ValueResolver;

/**
 * image 部品と、表の列の画像を描く。fit が contain なら全体を収め、cover なら枠を埋めて、はみ出しを切る。
 */
public final class ImageDrawer {

  private ImageDrawer() {}

  /** @param path 画像の部品の場所（読めないときに知らせる） */
  public static void draw(JsonObject image, String path, Rect rect, DrawContext context) {
    drawSource(image, sourceOf(image, context), path, rect, context);
  }

  /**
   * パスの決まった画像を描く。image 部品と、表の列の画像（一覧の行の値で選ぶ画像）で共通。
   *
   * @param image fit を持つ指定（image 部品か、表の列の image）
   * @param src 画像のパス。空なら描かない。形は描く前に確かめる
   * @param path 読めないときに知らせる場所（image 部品、表の列）
   */
  public static void drawSource(JsonObject image, String src, String path, Rect rect, DrawContext context) {
    if (src.isEmpty()) {
      context.trace().notDrawn(TraceEntry.HiddenReason.EMPTY_VALUE);
      return;
    }
    Picture picture = AssetPaths.isAssetPath(src) ? context.images().picture(src) : null;
    if (picture == null) {
      // code と message はブラウザ（ImageNode.vue・AssetImage.vue）と同じにする。
      Placeholder.draw(rect, Issue.error("render.asset_missing", path, "画像「" + src + "」を読み込めません"), "画像なし", context);
      return;
    }
    double scaleX = rect.width() / picture.width();
    double scaleY = rect.height() / picture.height();
    double scale =
        "cover".equals(image.string("fit", Defaults.IMAGE_FIT)) ? Math.max(scaleX, scaleY) : Math.min(scaleX, scaleY);
    double width = picture.width() * scale;
    double height = picture.height() * scale;
    Rect placed =
        new Rect(
            rect.x() + (rect.width() - width) / 2, rect.y() + (rect.height() - height) / 2, width, height);
    Canvas canvas = context.canvas();
    canvas.save();
    canvas.clip(rect);
    MissingGlyphs.report(context, path, picture.missingCharacters());
    picture.draw(canvas, placed);
    canvas.restore();
  }

  /**
   * 描く画像のパス。field なら印字データの値（空なら描かない）。値の形は印字データの検証で確かめるが、
   * 検証を通さずに描かれても外の場所を読まないよう、描く前にも形を確かめる。
   */
  private static String sourceOf(JsonObject image, DrawContext context) {
    if (!image.has("field")) {
      return image.string("src");
    }
    Object value = ValueResolver.resolve(image.string("field"), context.scope());
    return value instanceof String path ? path : "";
  }
}
