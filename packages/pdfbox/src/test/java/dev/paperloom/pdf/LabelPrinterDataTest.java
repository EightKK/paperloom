package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.paperloom.pdf.LabelPrinterData.Bitmap;
import dev.paperloom.pdf.LabelPrinterData.Language;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

/**
 * ラベルプリンタの言語のデータ（LabelPrinterData）。作ったデータの画像の命令を読み戻して、同じ PDF を
 * しきい値で白黒にした画像と1ドットずつ突き合わせる。命令の枠は、手で組んだバイト列と比べる。
 */
class LabelPrinterDataTest {

  private static final double POINTS_PER_MM = 72 / 25.4;

  /** 70×40mm のラベル。ページごとに、位置をずらした黒い四角と、細い縦線（バーコードの棒の代わり）を描く。 */
  private static byte[] labelPdf(int pages) throws IOException {
    try (PDDocument document = new PDDocument()) {
      PDRectangle size = new PDRectangle((float) (70 * POINTS_PER_MM), (float) (40 * POINTS_PER_MM));
      for (int page = 0; page < pages; page++) {
        PDPage pdfPage = new PDPage(size);
        document.addPage(pdfPage);
        try (PDPageContentStream content = new PDPageContentStream(document, pdfPage)) {
          content.addRect((float) ((5 + page * 10) * POINTS_PER_MM), (float) (10 * POINTS_PER_MM), 40, 30);
          for (int bar = 0; bar < 20; bar++) {
            content.addRect((float) ((30 + bar) * POINTS_PER_MM), (float) (25 * POINTS_PER_MM), 1.5f, 20);
          }
          content.fill();
        }
      }
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      document.save(output);
      return output.toByteArray();
    }
  }

  /** PDF を、データを作るときと同じ方法で白黒にした画像（ページの順）。 */
  private static List<Bitmap> expected(byte[] pdf, int dpi) {
    List<Bitmap> bitmaps = new ArrayList<>();
    PdfImages.renderEach(pdf, dpi, PdfImages.Color.GRAY, image -> bitmaps.add(Bitmap.of(image)));
    return bitmaps;
  }

  @Test
  void ZPLの画像を読み戻すとPDFを白黒にした画像と同じ() throws IOException {
    byte[] pdf = labelPdf(2);
    String zpl = new String(LabelPrinterData.create(pdf, Language.ZPL, 203, 1), StandardCharsets.US_ASCII);
    List<Bitmap> pages = ZplReader.read(zpl);
    List<Bitmap> expected = expected(pdf, 203);
    assertEquals(expected, pages);
    // 黒い所があることも確かめる（白紙どうしで一致していないこと）。
    assertTrue(expected.get(0).black(10 * 203 * 10 / 254, 319 - 15 * 203 * 10 / 254));
  }

  @Test
  void ZPLはページごとにラベルの大きさと部数を書く() throws IOException {
    String zpl = new String(LabelPrinterData.create(labelPdf(2), Language.ZPL, 203, 3), StandardCharsets.US_ASCII);
    // 70mm・40mm を 203dpi で 559・319 ドット（PdfImages と同じく端数は切り捨て）。
    assertEquals(2, count(zpl, "\\^XA\n\\^PW559\n\\^LL319\n\\^LH0,0\n\\^FO0,0\\^GFA,22330,22330,70,"));
    assertEquals(2, count(zpl, "\\^FS\n\\^PQ3\n\\^XZ\n"));
  }

  @Test
  void SBPLの画像を読み戻すとPDFを白黒にした画像と同じ() throws IOException {
    byte[] pdf = labelPdf(2);
    byte[] sbpl = LabelPrinterData.create(pdf, Language.SBPL, 300, 1);
    assertEquals(expected(pdf, 300), SbplReader.read(sbpl));
  }

  @Test
  void SBPLの1枚の枠() {
    // 10×3 ドット。1行目は左端の1ドット、3行目は右端の1ドットが黒。縦は8ドットの段にして白で埋める。
    byte[] rows = {(byte) 0x80, 0, 0, 0, 0, 0x40};
    Bitmap bitmap = new Bitmap(10, 3, 2, rows);
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    LabelPrinterData.writeSbpl(bitmap, 5, output);
    ByteArrayOutputStream expected = new ByteArrayOutputStream();
    expected.write(0x02);
    expected.writeBytes("\u001BA\u001BA100030010\u001BV0001\u001BH0001\u001BGB002001".getBytes(StandardCharsets.US_ASCII));
    expected.writeBytes(rows);
    expected.writeBytes(new byte[10]);
    expected.writeBytes("\u001BQ5\u001BZ".getBytes(StandardCharsets.US_ASCII));
    expected.write(0x03);
    assertArrayEquals(expected.toByteArray(), output.toByteArray());
  }

  @Test
  void ZPLの圧縮() {
    assertEquals("A", LabelPrinterData.zplRun('A', 1));
    assertEquals("HA", LabelPrinterData.zplRun('A', 2));
    assertEquals("YA", LabelPrinterData.zplRun('A', 19));
    assertEquals("gA", LabelPrinterData.zplRun('A', 20));
    assertEquals("hGA", LabelPrinterData.zplRun('A', 41));
    assertEquals("zYA", LabelPrinterData.zplRun('A', 419));
    assertEquals("zYAA", LabelPrinterData.zplRun('A', 420));
    // 1行目：80 の後は 0 で埋める（,）。2行目：同じ行（:）。3行目：全部 0（,）。4行目：01 の後は F で埋める（!）。
    byte[] rows = {(byte) 0x80, 0, 0, (byte) 0x80, 0, 0, 0, 0, 0, 0x01, (byte) 0xFF, (byte) 0xFF};
    Bitmap bitmap = new Bitmap(24, 4, 3, rows);
    assertEquals("8,:,01!", LabelPrinterData.zplHex(bitmap));
    assertEquals(bitmap, ZplReader.decode(LabelPrinterData.zplHex(bitmap), 24, 4, 3));
  }

  @Test
  void 範囲の外の指定は断る() throws IOException {
    byte[] pdf = labelPdf(1);
    assertThrows(IllegalArgumentException.class, () -> LabelPrinterData.create(pdf, Language.ZPL, 203, 0));
    assertThrows(IllegalArgumentException.class, () -> LabelPrinterData.create(pdf, Language.ZPL, 203, 100_000));
    assertThrows(IllegalArgumentException.class, () -> LabelPrinterData.create(pdf, Language.SBPL, 0, 1));
    // 1000mm 四方のページは、SBPL の4桁のドット・3桁の段を超える。
    assertThrows(
        IllegalArgumentException.class,
        () -> LabelPrinterData.writeSbpl(new Bitmap(8000, 8, 1000, new byte[8000]), 1, new ByteArrayOutputStream()));
  }

  private static int count(String text, String regex) {
    Matcher matcher = Pattern.compile(regex).matcher(text);
    int count = 0;
    while (matcher.find()) {
      count++;
    }
    return count;
  }

  /** ZPL の ^GFA を読み戻す（このライブラリが書く形だけを読む）。 */
  static final class ZplReader {

    private static final Pattern FIELD =
        Pattern.compile("\\^PW(\\d+)\n\\^LL(\\d+)\n.*?\\^GFA,(\\d+),(\\d+),(\\d+),([^\\^]*)\\^FS", Pattern.DOTALL);

    static List<Bitmap> read(String zpl) {
      List<Bitmap> pages = new ArrayList<>();
      Matcher matcher = FIELD.matcher(zpl);
      while (matcher.find()) {
        int width = Integer.parseInt(matcher.group(1));
        int height = Integer.parseInt(matcher.group(2));
        int bytesPerRow = Integer.parseInt(matcher.group(5));
        assertEquals(bytesPerRow * height, Integer.parseInt(matcher.group(3)));
        pages.add(decode(matcher.group(6), width, height, bytesPerRow));
      }
      return pages;
    }

    /** ZPL の圧縮した16進を、行のバイトに戻す。 */
    static Bitmap decode(String data, int width, int height, int bytesPerRow) {
      byte[] rows = new byte[bytesPerRow * height];
      StringBuilder row = new StringBuilder();
      String previous = null;
      int y = 0;
      int count = 0;
      for (int index = 0; index < data.length() && y < height; index++) {
        char character = data.charAt(index);
        if (character >= 'G' && character <= 'Y') {
          count += character - 'F';
        } else if (character >= 'g' && character <= 'z') {
          count += (character - 'f') * 20;
        } else if (character == ':' || character == ',' || character == '!') {
          String line =
              character == ':' ? previous : pad(row.toString(), bytesPerRow * 2, character == ',' ? '0' : 'F');
          y = store(rows, y, bytesPerRow, line);
          previous = line;
          row.setLength(0);
        } else {
          row.append(String.valueOf(character).repeat(Math.max(count, 1)));
          count = 0;
          if (row.length() == bytesPerRow * 2) {
            previous = row.toString();
            y = store(rows, y, bytesPerRow, previous);
            row.setLength(0);
          }
        }
      }
      assertEquals(height, y, "行の数");
      return new Bitmap(width, height, bytesPerRow, rows);
    }

    private static String pad(String row, int length, char fill) {
      return row + String.valueOf(fill).repeat(length - row.length());
    }

    private static int store(byte[] rows, int y, int bytesPerRow, String line) {
      for (int x = 0; x < bytesPerRow; x++) {
        rows[y * bytesPerRow + x] = (byte) Integer.parseInt(line.substring(x * 2, x * 2 + 2), 16);
      }
      return y + 1;
    }
  }

  /** SBPL の GB を読み戻す（このライブラリが書く形だけを読む）。 */
  static final class SbplReader {

    static List<Bitmap> read(byte[] sbpl) {
      List<Bitmap> pages = new ArrayList<>();
      int index = 0;
      while (index < sbpl.length) {
        assertEquals(0x02, sbpl[index]);
        String head = new String(sbpl, index + 1, 34, StandardCharsets.US_ASCII);
        // ESC A ESC A1 hhhh wwww ESC V0001 ESC H0001 ESC GB bbb ccc
        Matcher matcher =
            Pattern.compile("\u001BA\u001BA1(\\d{4})(\\d{4})\u001BV0001\u001BH0001\u001BGB(\\d{3})(\\d{3})")
                .matcher(head);
        assertTrue(matcher.matches(), head);
        int height = Integer.parseInt(matcher.group(1));
        int width = Integer.parseInt(matcher.group(2));
        int bytesPerRow = Integer.parseInt(matcher.group(3));
        int blocks = Integer.parseInt(matcher.group(4));
        assertEquals((height + 7) / 8, blocks);
        int start = index + 35;
        byte[] rows = new byte[bytesPerRow * height];
        System.arraycopy(sbpl, start, rows, 0, rows.length);
        int end = start + bytesPerRow * blocks * 8;
        String tail = new String(sbpl, end, sbpl.length - end, StandardCharsets.US_ASCII);
        Matcher trailer = Pattern.compile("^\u001BQ\\d+\u001BZ\u0003").matcher(tail);
        assertTrue(trailer.find(), "部数と終わり");
        pages.add(new Bitmap(width, height, bytesPerRow, rows));
        index = end + trailer.end();
      }
      return pages;
    }
  }
}
