package dev.paperloom.pdf.pagination;

import dev.paperloom.pdf.values.RenderScope;
import java.util.List;

/**
 * 描画する1ページ（用紙1枚）。
 *
 * @param scope このページの値。labelSheet の帳票では使わない（ラベルごとの scope を使う）
 * @param labels labelSheet の帳票で、この用紙に並べるラベル。それ以外の帳票では空
 */
public record RenderPage(RenderScope scope, List<RenderLabel> labels) {

  /**
   * ラベル用紙に並べる1枚のラベル。位置は描ける領域の左上からの距離（mm）。
   *
   * @param slotIndex 用紙の何番目の面か（0 から。使用済みの面も数える）
   */
  public record RenderLabel(int slotIndex, double xMm, double yMm, RenderScope scope) {}

  public boolean isLabelSheet() {
    return !labels.isEmpty();
  }
}
