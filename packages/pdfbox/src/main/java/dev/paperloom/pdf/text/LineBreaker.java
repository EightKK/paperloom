package dev.paperloom.pdf.text;

import java.util.ArrayList;
import java.util.List;

/**
 * 文字を枠の幅で折り返す。
 *
 * <ul>
 *   <li>改行文字では必ず改行する
 *   <li>折り返す位置は、Vue の描画（Chrome）と同じ規則で決める（{@link BreakOpportunities}。日本語の禁則を含む）
 *   <li>1語が枠より長いときは、文字の途中でも折り返す
 *   <li>行末の空白は、はみ出しとして数えない
 * </ul>
 */
public final class LineBreaker {

  private static final double EPSILON_PX = 1e-6;

  private LineBreaker() {}

  /** 改行文字だけで行に分ける（折り返さない）。 */
  public static List<String> paragraphs(String text) {
    return List.of(text.split("\n", -1));
  }

  /** 1段落を、幅 maxWidthPx に収まるように折り返す。 */
  public static List<ShapedText> wrap(ShapedText paragraph, double maxWidthPx) {
    if (paragraph.isEmpty() || paragraph.widthWithoutTrailingSpacesPx() <= maxWidthPx + EPSILON_PX) {
      return List.of(paragraph);
    }
    List<ShapedText> lines = new ArrayList<>();
    int lineStart = 0;
    int lineEnd = 0;
    for (int[] segment : segments(paragraph)) {
      if (fits(paragraph, lineStart, segment[1], maxWidthPx)) {
        lineEnd = segment[1];
        continue;
      }
      if (lineEnd > lineStart) {
        lines.add(paragraph.slice(lineStart, lineEnd));
        lineStart = lineEnd;
      }
      if (fits(paragraph, lineStart, segment[1], maxWidthPx)) {
        lineEnd = segment[1];
        continue;
      }
      // 1語が枠より長い：文字の途中で折り返す（overflow-wrap: anywhere）。
      for (int index = segment[0]; index < segment[1]; index++) {
        if (index > lineStart && !fits(paragraph, lineStart, index + 1, maxWidthPx)) {
          lines.add(paragraph.slice(lineStart, index));
          lineStart = index;
        }
      }
      lineEnd = segment[1];
    }
    if (lineEnd > lineStart || lines.isEmpty()) {
      lines.add(paragraph.slice(lineStart, lineEnd));
    }
    return lines;
  }

  private static boolean fits(ShapedText text, int from, int to, double maxWidthPx) {
    return text.slice(from, to).widthWithoutTrailingSpacesPx() <= maxWidthPx + EPSILON_PX;
  }

  /** 折り返してよい位置で区切った、文字の範囲 [始まり, 終わり) の並び。 */
  private static List<int[]> segments(ShapedText paragraph) {
    List<ShapedText.Glyph> glyphs = paragraph.glyphs();
    int[] codePoints = new int[glyphs.size()];
    for (int index = 0; index < codePoints.length; index++) {
      codePoints[index] = glyphs.get(index).codePoint();
    }
    boolean[] breaks = BreakOpportunities.of(codePoints);
    List<int[]> segments = new ArrayList<>();
    int start = 0;
    for (int index = 1; index <= codePoints.length; index++) {
      if (index == codePoints.length || breaks[index]) {
        segments.add(new int[] {start, index});
        start = index;
      }
    }
    return segments;
  }
}
