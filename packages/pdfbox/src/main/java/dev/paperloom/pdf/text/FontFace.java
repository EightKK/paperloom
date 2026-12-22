package dev.paperloom.pdf.text;

import java.io.IOException;
import java.io.UncheckedIOException;
import org.apache.fontbox.ttf.CmapLookup;
import org.apache.fontbox.ttf.GlyphData;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.apache.fontbox.ttf.VerticalMetricsTable;
import org.apache.fontbox.ttf.VerticalOriginTable;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

/**
 * 1つの書体（太さ違いは別の FontFace）。文字の幅を測り、PDF に埋め込む。
 * 1つの PDF を作る間だけ使う（スレッドをまたいで共有しない）。
 */
public final class FontFace {

  private final byte[] data;
  private final boolean vertical;
  private final TrueTypeFont font;
  private final CmapLookup cmap;
  private final int unitsPerEm;
  private final int ascender;
  private final int descender;
  private final PDDocument document;
  private PDType0Font pdfFont;

  FontFace(byte[] data, PDDocument document) {
    this(data, document, false);
  }

  /**
   * @param vertical 縦書き用にするか。縦書き用は、句読点やかっこなどを縦書きの字形（GSUB の vert）に置き換える
   */
  FontFace(byte[] data, PDDocument document, boolean vertical) {
    this.data = data;
    this.vertical = vertical;
    try {
      // 表は必要になったときに読まれるので、大きな日本語フォントでも解析は軽い。
      this.font = new TTFParser().parse(new RandomAccessReadBuffer(data));
      // PDFBox は書くときに fi・ffi などを合字の1字に置き換える。合字は PDF から文字を抽出（検索・コピー）できず、
      // 1文字ずつ測った幅とも合わない（右揃えの位置がずれる）ので使わない。縦書きの字形（vert）はこの指定と別に働く。
      font.setEnableGsub(false);
      if (vertical) {
        // vrt2 は英字を回した字形にも置き換えるので使わない（英字は描くときに回す）。
        font.enableGsubFeature("vert");
      }
      this.cmap = font.getUnicodeCmapLookup();
      this.unitsPerEm = font.getUnitsPerEm();
      this.ascender = font.getHorizontalHeader().getAscender();
      this.descender = Math.abs(font.getHorizontalHeader().getDescender());
    } catch (IOException error) {
      throw new UncheckedIOException("フォントを解析できません", error);
    }
    this.document = document;
  }

  /** その文字の字形があるか。 */
  public boolean hasGlyph(int codePoint) {
    return cmap.getGlyphId(codePoint) != 0;
  }

  /** 文字の送り幅（em に対する比）。字形がなければ .notdef の幅。 */
  public double advanceEm(int codePoint) {
    try {
      return font.getAdvanceWidth(cmap.getGlyphId(codePoint)) / (double) unitsPerEm;
    } catch (IOException error) {
      throw new UncheckedIOException("文字の幅を読めません", error);
    }
  }

  /** 縦書き用の書体か（字形を立てて描く）。 */
  public boolean isVertical() {
    return vertical;
  }

  /** 書体のデータ。同じ書体の縦書き用を探すのに使う。 */
  byte[] data() {
    return data;
  }

  /** 縦書きで立てて描くときの送り（em に対する比）。vmtx 表がなければ 1em。 */
  public double verticalAdvanceEm(int codePoint) {
    try {
      if (font.getVerticalMetrics() == null) {
        return 1;
      }
      return font.getAdvanceHeight(cmap.getGlyphId(codePoint)) / (double) unitsPerEm;
    } catch (IOException error) {
      throw new UncheckedIOException("文字の縦の送りを読めません", error);
    }
  }

  /**
   * 縦書きで立てて描くとき、字の枠の上端からベースラインまでの距離（px）。
   * VORG 表があればその値。なければ vmtx の上の余白と字形の上端から求め、字形の上端は
   * px の整数に切り上げる（Chrome が Skia の字形の外枠を使うのと同じ）。どちらもなければ hhea の ascender。
   */
  public double verticalOriginPx(int codePoint, double sizePx) {
    double scale = sizePx / unitsPerEm;
    try {
      int glyphId = cmap.getGlyphId(codePoint);
      VerticalOriginTable origin = font.getVerticalOrigin();
      if (origin != null) {
        return origin.getOriginY(glyphId) * scale;
      }
      VerticalMetricsTable metrics = font.getVerticalMetrics();
      GlyphData glyph = font.getGlyph() == null ? null : font.getGlyph().getGlyph(glyphId);
      if (metrics == null || glyph == null) {
        return ascender * scale;
      }
      return metrics.getTopSideBearing(glyphId) * scale + Math.ceil(glyph.getYMaximum() * scale - 1e-9);
    } catch (IOException error) {
      throw new UncheckedIOException("文字の縦の位置を読めません", error);
    }
  }

  /** ベースラインから上の高さ（em に対する比。hhea 表の値）。 */
  public double ascentEm() {
    return ascender / (double) unitsPerEm;
  }

  /** ベースラインから下の深さ（em に対する比）。 */
  public double descentEm() {
    return descender / (double) unitsPerEm;
  }

  /** PDF に埋め込むフォント。使った文字だけを埋め込む（保存するときに絞り込まれる）。 */
  public PDType0Font pdfFont() {
    if (pdfFont == null) {
      try {
        pdfFont = PDType0Font.load(document, font, true);
      } catch (IOException error) {
        throw new UncheckedIOException("フォントを PDF に埋め込めません", error);
      }
    }
    return pdfFont;
  }

  /** 解析に使った資源を閉じる。PDF を保存した後に呼ぶ。 */
  void close() {
    try {
      font.close();
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }
}
