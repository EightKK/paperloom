package dev.paperloom.pdf.draw;

import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.values.RenderScope;
import java.util.Map;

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
 */
public record DrawContext(
    Canvas canvas,
    FontSession fonts,
    ImageStore images,
    RenderScope scope,
    Map<String, JsonObject> formats,
    String font,
    int rowsPerPage,
    double pixelOriginY) {

  public Map<String, String> texts() {
    return scope.texts();
  }

  /** 部品の font。なければ帳票全体の書体。 */
  public String fontOf(JsonObject component) {
    return component.string("font", font);
  }
}
