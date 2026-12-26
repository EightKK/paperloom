package dev.paperloom.pdf.draw.image;

import dev.paperloom.pdf.draw.canvas.Canvas;
import dev.paperloom.pdf.draw.canvas.Rect;
import java.util.Collection;
import java.util.List;

/**
 * 描ける画像。ラスタ画像（PNG・JPEG・WebP）とベクター画像（SVG）を同じ形で扱う。
 */
public interface Picture {

  /** 縦横の比を決めるための幅（単位は画像ごと。比だけに使う）。 */
  double width();

  /** 縦横の比を決めるための高さ。 */
  double height();

  /** 画像の中の文字のうち、どの書体にもなくて描けなかった文字（文字を書体で描く SVG だけが持つ）。 */
  default Collection<String> missingCharacters() {
    return List.of();
  }

  /** 枠いっぱいに引き伸ばして描く。縦横の比は呼び出し側が枠で合わせる。 */
  void draw(Canvas canvas, Rect rect);
}
