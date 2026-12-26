package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.draw.image.ImageStore;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.trace.PageTrace;
import dev.paperloom.pdf.validation.Issue;
import dev.paperloom.pdf.values.RenderScope;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 1ページ（ラベル用紙では1枚のラベル）を描くときに、部品が参照するもの。
 *
 * @param canvas 描く先のページ
 * @param fonts 書体
 * @param images 画像
 * @param scope 値
 * @param formats 帳票定義の formats
 * @param font 帳票全体の書体（部品が font を持たないときに使う）
 * @param rowsPerPage fixedRows の帳票の1ページの行数（それ以外は 0）
 * @param pixelOriginY 文字のベースラインを px の整数にそろえるときの原点（描ける領域の上端。mm）
 * @param reporter 描くときに見つけた問題（{@link #report}）を受け取る関数
 * @param pageBounds 部品のはみ出しを確かめる、描ける領域（ラベル用紙では1面）。大きさの決まった帳票の body を描くときだけ持つ
 *     （flow の帳票は、ページの境で次のページへ続けるので確かめない）。持たなければ null
 * @param trace 描いたものの記録先。記録しないときは {@link PageTrace#OFF}
 */
public record DrawContext(
    Canvas canvas,
    FontSession fonts,
    ImageStore images,
    RenderScope scope,
    Map<String, JsonObject> formats,
    String font,
    int rowsPerPage,
    double pixelOriginY,
    Consumer<Issue> reporter,
    PageBounds pageBounds,
    PageTrace trace) {

  /** 部品のはみ出しを確かめない context。 */
  public DrawContext(
      Canvas canvas,
      FontSession fonts,
      ImageStore images,
      RenderScope scope,
      Map<String, JsonObject> formats,
      String font,
      int rowsPerPage,
      double pixelOriginY,
      Consumer<Issue> reporter) {
    this(canvas, fonts, images, scope, formats, font, rowsPerPage, pixelOriginY, reporter, null, PageTrace.OFF);
  }

  /** 問題を知らせる先のない context。ページに分ける・大きさを測るだけで、描かないときに使う。 */
  public DrawContext(
      Canvas canvas,
      FontSession fonts,
      ImageStore images,
      RenderScope scope,
      Map<String, JsonObject> formats,
      String font,
      int rowsPerPage,
      double pixelOriginY) {
    this(canvas, fonts, images, scope, formats, font, rowsPerPage, pixelOriginY, issue -> {}, null, PageTrace.OFF);
  }

  /** 描ける領域（ラベル用紙では1面）からのはみ出しを確かめながら描く context。 */
  public DrawContext withPageBounds(PageBounds bounds) {
    return new DrawContext(canvas, fonts, images, scope, formats, font, rowsPerPage, pixelOriginY, reporter, bounds, trace);
  }

  /** 描いたものを記録しながら描く context。 */
  public DrawContext withTrace(PageTrace pageTrace) {
    return new DrawContext(
        canvas, fonts, images, scope, formats, font, rowsPerPage, pixelOriginY, reporter, pageBounds, pageTrace);
  }

  public Map<String, String> texts() {
    return scope.texts();
  }

  /** 部品の font。なければ帳票全体の書体。 */
  public String fontOf(JsonObject component) {
    return component.string("font", font);
  }

  /**
   * 描くときに見つけた問題（描けなかった部品など）を知らせる。描画は止めない（代わりの印を描くなどして続ける）。
   * 何件目の印字データの何ページ目かは、この context を作った側（PageDrawer）が付ける。
   *
   * @param issue path は帳票定義の中の部品の場所（{@link ComponentPaths}。vue の data-pl-path と同じ）
   */
  public void report(Issue issue) {
    reporter.accept(issue);
  }

  /**
   * 部品を置いた枠が、描ける領域からはみ出していないかを確かめる（{@link PageBounds}）。はみ出しを確かめない context では何もしない。
   *
   * @param path 部品の場所（{@link ComponentPaths}）
   * @param rect 部品の枠（回す部品は、回した後の用紙の上の枠）
   */
  public void checkPageBounds(String path, Rect rect) {
    if (pageBounds != null) {
      pageBounds.check(path, rect);
    }
  }
}
