package dev.paperloom.pdf;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * PDF に描いた印（ROW001 のように、英大文字の後に3桁の数字）と、その位置をページごとに集める。
 * 描ける領域の外に描いて切られた文字も、ページの内容には残るので、文字を取り出すだけでは見えているかが分からない。
 * そのため文字の位置を1字ずつ拾い、印が描ける領域の中にあるかを確かめられるようにする。
 */
final class PageMarkers extends PDFTextStripper {

  /**
   * 1つの印。位置は用紙の左上からの pt。印の字（英大文字と数字）には下に出る部分がないので、下端はベースラインにする。
   *
   * @param page ページ（1から）
   */
  record Marker(String text, int page, double left, double top, double right, double bottom) {

    /** 用紙の大きさ（pt）と余白（mm）から決まる、描ける領域の中にあるか。 */
    boolean isInside(PDPage sheet, double marginMm) {
      double margin = marginMm / MM_PER_INCH * POINTS_PER_INCH;
      double width = sheet.getMediaBox().getWidth();
      double height = sheet.getMediaBox().getHeight();
      return left >= margin - TOLERANCE_PT
          && right <= width - margin + TOLERANCE_PT
          && top >= margin - TOLERANCE_PT
          && bottom <= height - margin + TOLERANCE_PT;
    }
  }

  private static final double MM_PER_INCH = 25.4;
  private static final double POINTS_PER_INCH = 72;
  /** 位置の比べ方の許し（pt）。長さの計算の丸めの差だけを許す。 */
  private static final double TOLERANCE_PT = 0.01;
  private static final Pattern MARKER = Pattern.compile("[A-Z]+\\d{3}");

  private final List<Marker> markers = new ArrayList<>();
  private final List<TextPosition> line = new ArrayList<>();

  private PageMarkers() throws IOException {}

  /** 文書のすべてのページの印を、描いた順に返す。 */
  static List<Marker> read(PDDocument document) throws IOException {
    PageMarkers stripper = new PageMarkers();
    stripper.getText(document);
    return stripper.markers;
  }

  /** 文字を1字ずつ受け取り、同じベースラインに続く文字を1行にまとめる（重なった文字を除く処理などは通さない）。 */
  @Override
  protected void processTextPosition(TextPosition text) {
    if (!line.isEmpty() && Math.abs(line.get(0).getYDirAdj() - text.getYDirAdj()) > TOLERANCE_PT) {
      flushLine();
    }
    line.add(text);
  }

  @Override
  protected void endPage(PDPage page) throws IOException {
    flushLine();
    super.endPage(page);
  }

  private void flushLine() {
    StringBuilder text = new StringBuilder();
    List<TextPosition> owners = new ArrayList<>();
    for (TextPosition glyph : line) {
      for (int index = 0; index < glyph.getUnicode().length(); index++) {
        text.append(glyph.getUnicode().charAt(index));
        owners.add(glyph);
      }
    }
    Matcher matcher = MARKER.matcher(text);
    while (matcher.find()) {
      markers.add(markerOf(matcher.group(), owners.subList(matcher.start(), matcher.end())));
    }
    line.clear();
  }

  private Marker markerOf(String text, List<TextPosition> glyphs) {
    double left = Double.POSITIVE_INFINITY;
    double top = Double.POSITIVE_INFINITY;
    double right = Double.NEGATIVE_INFINITY;
    double bottom = Double.NEGATIVE_INFINITY;
    for (TextPosition glyph : glyphs) {
      left = Math.min(left, glyph.getXDirAdj());
      right = Math.max(right, glyph.getXDirAdj() + glyph.getWidthDirAdj());
      top = Math.min(top, glyph.getYDirAdj() - glyph.getHeightDir());
      bottom = Math.max(bottom, glyph.getYDirAdj());
    }
    return new Marker(text, getCurrentPageNo(), left, top, right, bottom);
  }
}
