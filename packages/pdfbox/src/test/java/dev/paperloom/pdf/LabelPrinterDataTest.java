package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.paperloom.pdf.LabelPrinterData.Bitmap;
import dev.paperloom.pdf.LabelPrinterData.Language;
import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.text.FontLibrary;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
    LabelPrinterData.renderEach(pdf, dpi, bitmaps::add);
    return bitmaps;
  }

  /** 幅と高さ（mm）の白紙のページ1枚。 */
  private static byte[] blankPdf(double widthMm, double heightMm) throws IOException {
    try (PDDocument document = new PDDocument()) {
      document.addPage(new PDPage(new PDRectangle((float) (widthMm * POINTS_PER_MM), (float) (heightMm * POINTS_PER_MM))));
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      document.save(output);
      return output.toByteArray();
    }
  }

  @Test
  void 回転したPDFの寸法と端の黒い領域を両言語で保つ() throws IOException {
    try (PDDocument document = new PDDocument()) {
      for (int angle : List.of(0, 90, 180, 270)) {
        PDPage page = new PDPage(new PDRectangle(144, 72));
        page.setRotation(angle);
        document.addPage(page);
        try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
          stream.addRect(8, 8, 128, 56);
          stream.fill();
        }
      }
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      document.save(output);
      byte[] pdf = output.toByteArray();
      List<Bitmap> pages = ZplReader.read(
          new String(LabelPrinterData.create(pdf, Language.ZPL, 72, 1), StandardCharsets.US_ASCII));
      assertEquals(pages, SbplReader.read(LabelPrinterData.create(pdf, Language.SBPL, 72, 1)));
      assertEquals(List.of(144, 72, 144, 72), pages.stream().map(Bitmap::width).toList());
      assertEquals(List.of(72, 144, 72, 144), pages.stream().map(Bitmap::height).toList());
      for (Bitmap page : pages) {
        assertTrue(page.black(page.width() - 12, page.height() - 12));
      }
    }
  }

  @Test
  void ラベルプリンタの解像度の呼び名はドット毎mmの密度で描く() throws IOException {
    assertEquals(203.2, LabelPrinterData.dotsPerInch(203), 1e-9);
    assertEquals(304.8, LabelPrinterData.dotsPerInch(305), 1e-9);
    assertEquals(609.6, LabelPrinterData.dotsPerInch(609), 1e-9);
    assertEquals(300, LabelPrinterData.dotsPerInch(300), 1e-9);
    assertEquals(600, LabelPrinterData.dotsPerInch(600), 1e-9);
    // 60mm は 203（8 ドット/mm）で 480 ドット、305（12 ドット/mm）で 720 ドット、300 で 708.66 → 709 ドット。
    for (int[] dpiAndDots : new int[][] {{203, 480}, {305, 720}, {609, 1440}, {300, 709}}) {
      Bitmap bitmap = expected(blankPdf(60, 10), dpiAndDots[0]).get(0);
      assertEquals(dpiAndDots[1], bitmap.width(), dpiAndDots[0] + "dpi");
    }
  }

  @Test
  void ZPLの画像は1つのGFが99999バイト以下になるよう帯に分ける() throws IOException {
    // 100×150mm を 203dpi（8 ドット/mm）で 800×1200 ドット、1行 100 バイトで全体は 120000 バイト。
    byte[] pdf = blankPdf(100, 150);
    String zpl = new String(LabelPrinterData.create(pdf, Language.ZPL, 203, 1), StandardCharsets.US_ASCII);
    Matcher fields = Pattern.compile("\\^FO0,(\\d+)\\^GFA,(\\d+),").matcher(zpl);
    List<String> bands = new ArrayList<>();
    while (fields.find()) {
      assertTrue(Integer.parseInt(fields.group(2)) <= 99_999, zpl);
      bands.add(fields.group(1) + ":" + fields.group(2));
    }
    // 99999 / 100 = 999 行ずつ。
    assertEquals(List.of("0:99900", "999:20100"), bands);
    Bitmap bitmap = ZplReader.read(zpl).get(0);
    assertEquals(List.of(800, 1200), List.of(bitmap.width(), bitmap.height()));
    assertEquals(expected(pdf, 203).get(0), bitmap);
  }

  @Test
  void ZPLの画像を読み戻すとPDFを白黒にした画像と同じ() throws IOException {
    byte[] pdf = labelPdf(2);
    String zpl = new String(LabelPrinterData.create(pdf, Language.ZPL, 203, 1), StandardCharsets.US_ASCII);
    List<Bitmap> pages = ZplReader.read(zpl);
    List<Bitmap> expected = expected(pdf, 203);
    assertEquals(expected, pages);
    // 黒い所があることも確かめる（白紙どうしで一致していないこと）。
    assertTrue(expected.get(0).black(10 * 8, 320 - 15 * 8));
  }

  @Test
  void ZPLはページごとにラベルの大きさと部数を書く() throws IOException {
    String zpl = new String(LabelPrinterData.create(labelPdf(2), Language.ZPL, 203, 3), StandardCharsets.US_ASCII);
    // 70mm・40mm を 203dpi（8 ドット/mm）で 560・320 ドット。
    assertEquals(2, count(zpl, "\\^XA\n\\^PW560\n\\^LL320\n\\^LH0,0\n\\^FO0,0\\^GFA,22400,22400,70,"));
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
    // 8000×8 ドットの画像は、1行が 1000 バイトで、SBPL の図形の命令の横（3桁のバイトの数）を超える。
    assertThrows(
        IllegalArgumentException.class,
        () -> LabelPrinterData.writeSbpl(new Bitmap(8000, 8, 1000, new byte[8000]), 1, new ByteArrayOutputStream()));
  }

  /** 長い Code 128。モジュールの数が多いほど、棒の幅の崩れが見つかりやすい。 */
  private static final String LONG_CODE = "PAPERLOOM-0123456789-ABCDEFGHIJKLMNOPQRSTUVWXYZ-LABEL-PRINTER";

  /**
   * 実際の帳票の描画（PaperloomPdf、labelPrinterDpi）で、moduleMm 0.25 の Code 128 を描き、どの棒と空白もモジュールの
   * 整数倍のドットになることを確かめる。左端の位置は、どの解像度でもドットのちょうど半分になる所を含める（2.0625mm は 8・24 ドット/mm、
   * 2.125mm は 12 ドット/mm で半分）。
   */
  @Test
  void バーコードの棒と空白はモジュールの整数倍のドットになる() {
    Path fonts = RenderCommandTest.fontsOrSkip();
    PaperloomPdf renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assets(src -> null).build();
    int widthModules = Barcodes.encode("code128", LONG_CODE, "M").widthModules();
    double widthMm = widthModules * 0.25;
    for (double xMm : List.of(2.0, 2.0625, 2.125, 2.1875)) {
      String definition =
          """
          {"formatVersion":1,"id":"bars","version":1,"title":"bars",
           "paper":{"widthMm":%s,"heightMm":20,"marginMm":0},"pagination":{"mode":"single"},
           "inputs":{"values":{"code":{"type":"string","required":true}}},
           "body":{"type":"box","children":[
             {"type":"barcode","symbology":"code128","field":"code","moduleMm":0.25,
              "xMm":%s,"yMm":5,"widthMm":%s,"heightMm":10}]}}
          """
              .formatted(widthMm + 10, xMm, widthMm);
      for (int dpi : List.of(203, 305, 609)) {
        byte[] pdf =
            renderer.render(
                RenderDiagnosticsTest.definition(definition),
                RenderDiagnosticsTest.records("code", LONG_CODE),
                RenderOptions.builder().labelPrinterDpi(dpi).build());
        int moduleDots = switch (dpi) {
          case 203 -> 2;
          case 305 -> 3;
          default -> 6;
        };
        Bitmap bitmap = SbplReader.read(LabelPrinterData.create(pdf, Language.SBPL, dpi, 1)).get(0);
        List<Integer> runs = runs(bitmap, bitmap.height() / 2);
        String where = "x " + xMm + "mm, " + dpi + "dpi, 棒と空白 " + runs;
        assertEquals(widthModules * moduleDots, runs.stream().mapToInt(Integer::intValue).sum(), where);
        assertTrue(runs.stream().allMatch(run -> run % moduleDots == 0), where);
      }
    }
  }

  /**
   * 90 度回したバーコードも、棒（縦に並ぶ）と空白がモジュールの整数倍のドットになる。枠の幅と高さは回した後の用紙の
   * 上での大きさなので、縦に長い枠にする。
   */
  @Test
  void 回したバーコードの棒と空白もモジュールの整数倍のドットになる() {
    Path fonts = RenderCommandTest.fontsOrSkip();
    PaperloomPdf renderer = PaperloomPdf.builder().fonts(FontLibrary.fromDirectory(fonts)).assets(src -> null).build();
    int widthModules = Barcodes.encode("code128", LONG_CODE, "M").widthModules();
    double widthMm = widthModules * 0.25;
    double size = widthMm + 20;
    String definition =
        """
        {"formatVersion":1,"id":"bars","version":1,"title":"bars",
         "paper":{"widthMm":%s,"heightMm":%s,"marginMm":0},"pagination":{"mode":"single"},
         "inputs":{"values":{"code":{"type":"string","required":true}}},
         "body":{"type":"box","children":[
           {"type":"barcode","symbology":"code128","field":"code","moduleMm":0.25,"rotateDeg":90,
            "xMm":%s,"yMm":10.0625,"widthMm":10,"heightMm":%s}]}}
        """
            .formatted(size, size, size / 2 - 5 + 0.0625, widthMm);
    for (int dpi : List.of(203, 305, 609)) {
      byte[] pdf =
          renderer.render(
              RenderDiagnosticsTest.definition(definition),
              RenderDiagnosticsTest.records("code", LONG_CODE),
              RenderOptions.builder().labelPrinterDpi(dpi).build());
      int moduleDots = dpi == 203 ? 2 : dpi == 305 ? 3 : 6;
      Bitmap bitmap = SbplReader.read(LabelPrinterData.create(pdf, Language.SBPL, dpi, 1)).get(0);
      List<Integer> runs = columnRuns(bitmap, bitmap.width() / 2);
      String where = dpi + "dpi, 棒と空白 " + runs;
      assertEquals(widthModules * moduleDots, runs.stream().mapToInt(Integer::intValue).sum(), where);
      assertTrue(runs.stream().allMatch(run -> run % moduleDots == 0), where);
    }
  }

  /** 1列の、最初の黒から最後の黒までの、黒と白の続く長さ（ドット）。 */
  private static List<Integer> columnRuns(Bitmap bitmap, int x) {
    byte[] rows = new byte[bitmap.height()];
    for (int y = 0; y < bitmap.height(); y++) {
      rows[y] = (byte) (bitmap.black(x, y) ? 0x80 : 0);
    }
    return runs(new Bitmap(1, bitmap.height(), 1, rows), 0, true);
  }

  private static List<Integer> runs(Bitmap bitmap, int y) {
    return runs(bitmap, y, false);
  }

  /** 1行（column なら、1ドット幅の画像を縦に読む）の、最初の黒から最後の黒までの、黒と白の続く長さ（ドット）。 */
  private static List<Integer> runs(Bitmap bitmap, int y, boolean column) {
    if (column) {
      boolean[] line = new boolean[bitmap.height()];
      for (int index = 0; index < line.length; index++) {
        line[index] = bitmap.black(0, index);
      }
      return runsOf(line);
    }
    boolean[] line = new boolean[bitmap.width()];
    for (int index = 0; index < line.length; index++) {
      line[index] = bitmap.black(index, y);
    }
    return runsOf(line);
  }

  private static List<Integer> runsOf(boolean[] line) {
    int first = 0;
    while (!line[first]) {
      first++;
    }
    int last = line.length - 1;
    while (!line[last]) {
      last--;
    }
    List<Integer> runs = new ArrayList<>();
    int start = first;
    for (int x = first + 1; x <= last + 1; x++) {
      if (x > last || line[x] != line[start]) {
        runs.add(x - start);
        start = x;
      }
    }
    return runs;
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

    private static final Pattern LABEL = Pattern.compile("\\^XA\n\\^PW(\\d+)\n\\^LL(\\d+)\n(.*?)\\^XZ", Pattern.DOTALL);
    private static final Pattern FIELD = Pattern.compile("\\^FO0,(\\d+)\\^GFA,(\\d+),(\\d+),(\\d+),([^\\^]*)\\^FS");

    /** ラベルごとに、帯（^FO0,y^GFA）を上から読んでつなぐ。 */
    static List<Bitmap> read(String zpl) {
      List<Bitmap> pages = new ArrayList<>();
      Matcher label = LABEL.matcher(zpl);
      while (label.find()) {
        int width = Integer.parseInt(label.group(1));
        int height = Integer.parseInt(label.group(2));
        ByteArrayOutputStream rows = new ByteArrayOutputStream();
        int bytesPerRow = (width + 7) / 8;
        Matcher field = FIELD.matcher(label.group(3));
        while (field.find()) {
          assertEquals(rows.size() / bytesPerRow, Integer.parseInt(field.group(1)), "帯の位置");
          assertEquals(bytesPerRow, Integer.parseInt(field.group(4)));
          int total = Integer.parseInt(field.group(2));
          assertEquals(total, Integer.parseInt(field.group(3)));
          rows.writeBytes(decode(field.group(5), width, total / bytesPerRow, bytesPerRow).rows());
        }
        assertEquals(bytesPerRow * height, rows.size(), "行の数");
        pages.add(new Bitmap(width, height, bytesPerRow, rows.toByteArray()));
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
