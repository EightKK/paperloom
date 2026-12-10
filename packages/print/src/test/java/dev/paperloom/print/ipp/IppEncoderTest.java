package dev.paperloom.print.ipp;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.paperloom.print.PrintOptions;
import dev.paperloom.print.PrinterAddress;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 要求の符号化を、手で組み立てたバイト列と1バイトずつ比べる。RFC 8010 の付録 A（Print-Job の要求の例）と同じく、
 * 1行に1つの欄（タグ・名前の長さと名前・値の長さと値）を書く。
 */
class IppEncoderTest {

  static final PrinterAddress PRINTER = PrinterAddress.parse("ipp://printer.example.com/ipp/print");

  static final String PRINTER_URI = "ipp://printer.example.com:631/ipp/print";

  @Test
  void すべての指定を付けた_Print_Job_を_RFC_8010_の形で符号化する() {
    PrintOptions options = PrintOptions.builder()
        .copies(20)
        .sides(PrintOptions.Sides.TWO_SIDED_LONG_EDGE)
        .colorMode(PrintOptions.ColorMode.MONOCHROME)
        .scaling(PrintOptions.Scaling.ACTUAL_SIZE)
        .mediaSizeMm(210, 297)
        .mediaSource("tray-2")
        .jobName("納品書")
        .userName("tanaka")
        .strict(true)
        .build();
    byte[] expected = new TestBytes()
        .hex("02 00").hex("00 02").hex("00 00 00 01")       // 版 2.0、Print-Job、要求の番号 1
        .hex("01")                                          // 操作の属性
        .hex("47").text("attributes-charset").text("utf-8")
        .hex("48").text("attributes-natural-language").text("en")
        .hex("45").text("printer-uri").text(PRINTER_URI)
        .hex("42").text("requesting-user-name").text("tanaka")
        .hex("42").text("job-name").text("納品書")
        .hex("22").text("ipp-attribute-fidelity").hex("00 01 01")
        .hex("49").text("document-format").text("application/pdf")
        .hex("02")                                          // ジョブの属性
        .hex("21").text("copies").hex("00 04 00 00 00 14")
        .hex("44").text("sides").text("two-sided-long-edge")
        .hex("44").text("print-color-mode").text("monochrome")
        .hex("44").text("print-scaling").text("none")
        .hex("34").text("media-col").hex("00 00")           // コレクションの始まり（値は空）
        .hex("4a 00 00").text("media-size")                 // メンバーの名前
        .hex("34 00 00 00 00")                              // 入れ子のコレクション（名前も値も空）
        .hex("4a 00 00").text("x-dimension")
        .hex("21 00 00 00 04 00 00 52 08")                  // 210 mm = 21000（1/100 mm）
        .hex("4a 00 00").text("y-dimension")
        .hex("21 00 00 00 04 00 00 74 04")                  // 297 mm = 29700
        .hex("37 00 00 00 00")                              // 入れ子の終わり
        .hex("4a 00 00").text("media-source")
        .hex("44 00 00").text("tray-2")
        .hex("37 00 00 00 00")                              // media-col の終わり
        .hex("03")
        .toArray();

    byte[] actual = encode(IppOperation.PRINT_JOB, IppRequests.printJob(PRINTER, "application/pdf", options));

    assertBytes(expected, actual);
  }

  @Test
  void 用紙の名前と他の指定を付けた_Print_Job_を全体で符号化する() {
    // 用紙の名前（media）は media-col と一緒に使えない。そちらの組み合わせで、要求の全体を突き合わせる。
    // strict でないときは ipp-attribute-fidelity を付けない（プリンタの既定に任せる）。
    PrintOptions options = PrintOptions.builder()
        .copies(1)
        .sides(PrintOptions.Sides.ONE_SIDED)
        .colorMode(PrintOptions.ColorMode.AUTO)
        .scaling(PrintOptions.Scaling.FIT)
        .mediaName("na_letter_8.5x11in")
        .jobName("Label")
        .userName("sato")
        .build();
    byte[] expected = new TestBytes()
        .hex("02 00").hex("00 02").hex("00 00 00 01")       // 版 2.0、Print-Job、要求の番号 1
        .hex("01")
        .hex("47").text("attributes-charset").text("utf-8")
        .hex("48").text("attributes-natural-language").text("en")
        .hex("45").text("printer-uri").text(PRINTER_URI)
        .hex("42").text("requesting-user-name").text("sato")
        .hex("42").text("job-name").text("Label")
        .hex("49").text("document-format").text("image/pwg-raster")
        .hex("02")
        .hex("21").text("copies").hex("00 04 00 00 00 01")
        .hex("44").text("sides").text("one-sided")
        .hex("44").text("print-color-mode").text("auto")
        .hex("44").text("print-scaling").text("fit")
        .hex("44").text("media").text("na_letter_8.5x11in")
        .hex("03")
        .toArray();

    byte[] actual = encode(IppOperation.PRINT_JOB, IppRequests.printJob(PRINTER, "image/pwg-raster", options));

    assertBytes(expected, actual);
  }

  @Test
  void 指定のない_Print_Job_はジョブの属性のグループを付けない() {
    byte[] expected = new TestBytes()
        .hex("02 00 00 02 00 00 00 01")
        .hex("01")
        .hex("47").text("attributes-charset").text("utf-8")
        .hex("48").text("attributes-natural-language").text("en")
        .hex("45").text("printer-uri").text(PRINTER_URI)
        .hex("42").text("requesting-user-name").text("paperloom")
        .hex("42").text("job-name").text("Paperloom")
        .hex("49").text("document-format").text("application/octet-stream")
        .hex("03")
        .toArray();

    byte[] actual = encode(
        IppOperation.PRINT_JOB, IppRequests.printJob(PRINTER, "application/octet-stream", PrintOptions.DEFAULT));

    assertBytes(expected, actual);
  }

  @Test
  void 用紙の名前は_media_の_keyword_で送る() {
    PrintOptions options = PrintOptions.builder().mediaName("iso_a4_210x297mm").build();
    byte[] expected = new TestBytes()
        .hex("02")
        .hex("44").text("media").text("iso_a4_210x297mm")
        .hex("03")
        .toArray();

    byte[] actual = encode(IppOperation.PRINT_JOB, IppRequests.printJob(PRINTER, "application/pdf", options));

    assertBytes(expected, tail(actual, expected.length));
  }

  @Test
  void keyword_の文字だけでない用紙の名前と給紙口は_name_で送る() {
    // media と media-source は keyword | name。keyword は英小文字・数字・- _ . だけなので、大文字を含む値は name にする。
    PrintOptions named = PrintOptions.builder().mediaName("Letter.Plain").build();
    PrintOptions source = PrintOptions.builder().mediaSource("Tray-1").build();
    byte[] expectedNamed = new TestBytes()
        .hex("02")
        .hex("42").text("media").text("Letter.Plain")
        .hex("03")
        .toArray();
    byte[] expectedSource = new TestBytes()
        .hex("02")
        .hex("34").text("media-col").hex("00 00")
        .hex("4a 00 00").text("media-source")
        .hex("42 00 00").text("Tray-1")
        .hex("37 00 00 00 00")
        .hex("03")
        .toArray();

    byte[] actualNamed = encode(IppOperation.PRINT_JOB, IppRequests.printJob(PRINTER, "application/pdf", named));
    byte[] actualSource = encode(IppOperation.PRINT_JOB, IppRequests.printJob(PRINTER, "application/pdf", source));

    assertBytes(expectedNamed, tail(actualNamed, expectedNamed.length));
    assertBytes(expectedSource, tail(actualSource, expectedSource.length));
  }

  @Test
  void Get_Printer_Attributes_は問い合わせる属性を_1setOf_keyword_で並べる() {
    byte[] expected = new TestBytes()
        .hex("02 00").hex("00 0b").hex("00 00 00 01")
        .hex("01")
        .hex("47").text("attributes-charset").text("utf-8")
        .hex("48").text("attributes-natural-language").text("en")
        .hex("45").text("printer-uri").text(PRINTER_URI)
        .hex("42").text("requesting-user-name").text("paperloom")
        .hex("44").text("requested-attributes").text("printer-state")
        .hex("44 00 00").text("printer-state-reasons")           // 2つ目からの値は名前が空
        .hex("44 00 00").text("printer-is-accepting-jobs")
        .hex("44 00 00").text("printer-make-and-model")
        .hex("44 00 00").text("document-format-supported")
        .hex("03")
        .toArray();

    byte[] actual = encode(IppOperation.GET_PRINTER_ATTRIBUTES, IppRequests.getPrinterAttributes(PRINTER, "paperloom"));

    assertBytes(expected, actual);
  }

  @Test
  void Get_Job_Attributes_と_Cancel_Job_は送り先の直後にジョブの番号を置く() {
    byte[] target = new TestBytes()
        .hex("01")
        .hex("47").text("attributes-charset").text("utf-8")
        .hex("48").text("attributes-natural-language").text("en")
        .hex("45").text("printer-uri").text(PRINTER_URI)
        .hex("21").text("job-id").hex("00 04 00 00 01 00")
        .hex("42").text("requesting-user-name").text("paperloom")
        .toArray();
    byte[] getJob = new TestBytes()
        .hex("02 00 00 09 00 00 00 01").raw(target)
        .hex("44").text("requested-attributes").text("job-id")
        .hex("44 00 00").text("job-state")
        .hex("44 00 00").text("job-state-reasons")
        .hex("03")
        .toArray();
    byte[] cancel = new TestBytes().hex("02 00 00 08 00 00 00 01").raw(target).hex("03").toArray();

    assertBytes(
        getJob, encode(IppOperation.GET_JOB_ATTRIBUTES, IppRequests.getJobAttributes(PRINTER, "paperloom", 256)));
    assertBytes(cancel, encode(IppOperation.CANCEL_JOB, IppRequests.cancelJob(PRINTER, "paperloom", 256)));
  }

  @Test
  void 長い名前は_UTF_8_で_255_バイトに文字の途中で切らずに収める() {
    // 1 バイトの文字の後に 4 バイトの絵文字を並べる。63 個（253 バイト）までは入り、64 個目は収まらない。
    String jobName = "a" + "😀".repeat(100);
    String userName = "あ".repeat(100);
    PrintOptions options = PrintOptions.builder().jobName(jobName).userName(userName).build();

    IppGroup operation = IppRequests.printJob(PRINTER, "application/pdf", options).get(0);

    assertEquals("a" + "😀".repeat(63), operation.attribute("job-name").orElseThrow().firstText().orElseThrow());
    assertEquals("あ".repeat(85), operation.attribute("requesting-user-name").orElseThrow().firstText().orElseThrow());
  }

  @Test
  void 言語の付いた文字列と長すぎる値は符号化しない() {
    IppGroup withLanguage = new IppGroup(IppTag.OPERATION_ATTRIBUTES,
        List.of(IppAttribute.of("status-message", new IppValue.Text(IppTag.TEXT_WITH_LANGUAGE, "x"))));
    IppGroup tooLong = new IppGroup(IppTag.OPERATION_ATTRIBUTES,
        List.of(IppAttribute.of("job-name", IppValue.name("x".repeat(70_000)))));

    assertThrows(IllegalArgumentException.class, () -> encode(IppOperation.PRINT_JOB, List.of(withLanguage)));
    assertThrows(IllegalArgumentException.class, () -> encode(IppOperation.PRINT_JOB, List.of(tooLong)));
  }

  private static byte[] encode(int operationId, List<IppGroup> groups) {
    return IppEncoder.encode(new IppMessage(IppMessage.VERSION_2_0, operationId, 1, groups));
  }

  private static byte[] tail(byte[] bytes, int length) {
    return Arrays.copyOfRange(bytes, bytes.length - length, bytes.length);
  }

  /** 違ったときに、どこが違うかを読めるよう 16 進で比べる。 */
  private static void assertBytes(byte[] expected, byte[] actual) {
    HexFormat hex = HexFormat.ofDelimiter(" ");
    assertEquals(hex.formatHex(expected), hex.formatHex(actual));
    assertArrayEquals(expected, actual);
  }
}
