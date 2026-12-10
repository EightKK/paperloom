package dev.paperloom.print.ipp;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.paperloom.print.PrintException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 応答の読み取り。値の型ごとの読み方と、グループ・コレクションの組み立て。 */
class IppDecoderTest {

  /** 版 2.0、successful-ok、要求の番号 7、操作の属性のグループの始まりまで。 */
  static TestBytes header() {
    return new TestBytes().hex("02 00 00 00 00 00 00 07").hex("01")
        .hex("47").text("attributes-charset").text("utf-8")
        .hex("48").text("attributes-natural-language").text("en");
  }

  @Test
  void 見出しの版と状態と要求の番号を読む() {
    byte[] bytes = new TestBytes().hex("01 01 04 0a 12 34 56 78 03").toArray();

    IppMessage message = IppDecoder.decode(bytes);

    assertEquals(new IppMessage(0x0101, 0x040A, 0x12345678, List.of()), message);
  }

  @Test
  void 名前の空の値は直前の属性の値として続ける() {
    byte[] bytes = header()
        .hex("04")
        .hex("44").text("printer-state-reasons").text("media-empty-error")
        .hex("44 00 00").text("toner-low-warning")
        .hex("44 00 00").text("cover-open-error")
        .hex("49").text("document-format-supported").text("application/pdf")
        .hex("03")
        .toArray();

    IppMessage message = IppDecoder.decode(bytes);

    IppAttribute reasons = message.attribute(IppTag.PRINTER_ATTRIBUTES, "printer-state-reasons").orElseThrow();
    assertEquals(List.of("media-empty-error", "toner-low-warning", "cover-open-error"), reasons.texts());
    assertEquals(
        List.of("printer-state-reasons", "document-format-supported"), message.names(IppTag.PRINTER_ATTRIBUTES));
  }

  @Test
  void 入れ子のコレクションを読む() {
    byte[] bytes = header()
        .hex("04")
        .hex("34").text("media-col-default").hex("00 00")
        .hex("4a 00 00").text("media-size")
        .hex("34 00 00 00 00")
        .hex("4a 00 00").text("x-dimension").hex("21 00 00 00 04 00 00 52 08")
        .hex("4a 00 00").text("y-dimension").hex("21 00 00 00 04 00 00 74 04")
        .hex("37 00 00 00 00")
        .hex("4a 00 00").text("media-type").hex("44 00 00").text("stationery")
        .hex("44 00 00").text("labels")                            // メンバーの2つ目の値
        .hex("37 00 00 00 00")
        .hex("34 00 00 00 00 37 00 00 00 00")                      // 属性の2つ目の値（空のコレクション）
        .hex("03")
        .toArray();

    IppAttribute media =
        IppDecoder.decode(bytes).attribute(IppTag.PRINTER_ATTRIBUTES, "media-col-default").orElseThrow();

    IppValue expected = IppValue.collection(
        IppAttribute.of("media-size", IppValue.collection(
            IppAttribute.of("x-dimension", IppValue.integer(21000)),
            IppAttribute.of("y-dimension", IppValue.integer(29700)))),
        IppAttribute.of("media-type", IppValue.keyword("stationery"), IppValue.keyword("labels")));
    assertEquals(List.of(expected, IppValue.collection()), media.values());
  }

  @Test
  void 帯域外の値はタグと空のバイト列で持つ() {
    byte[] bytes = header()
        .hex("04")
        .hex("13").text("printer-state-message").hex("00 00")
        .hex("12").text("printer-location").hex("00 00")
        .hex("05")
        .hex("10").text("sides").hex("00 00")
        .hex("03")
        .toArray();

    IppMessage message = IppDecoder.decode(bytes);

    assertEquals(List.of(new IppValue.Raw(IppTag.NO_VALUE, new byte[0])),
        message.attribute(IppTag.PRINTER_ATTRIBUTES, "printer-state-message").orElseThrow().values());
    assertEquals(List.of(new IppValue.Raw(IppTag.UNKNOWN, new byte[0])),
        message.attribute(IppTag.PRINTER_ATTRIBUTES, "printer-location").orElseThrow().values());
    assertEquals(List.of("sides"), message.names(IppTag.UNSUPPORTED_ATTRIBUTES));
  }

  @Test
  void 言語の付いた文字列は文字列だけを読む() {
    byte[] value = new TestBytes().text("ja").text("用紙がありません").toArray();
    byte[] bytes = header()
        .hex("35").text("status-message").hex(String.format("%02x %02x", value.length >>> 8, value.length & 0xFF))
        .raw(value)
        .hex("03")
        .toArray();

    IppAttribute message =
        IppDecoder.decode(bytes).attribute(IppTag.OPERATION_ATTRIBUTES, "status-message").orElseThrow();

    assertEquals(List.of(new IppValue.Text(IppTag.TEXT_WITH_LANGUAGE, "用紙がありません")), message.values());
  }

  @Test
  void いくつものグループを順に読み_同じタグのグループも分けて持つ() {
    byte[] bytes = header()
        .hex("02").hex("21").text("job-id").hex("00 04 00 00 00 01")
        .hex("02").hex("21").text("job-id").hex("00 04 00 00 00 02")
        .hex("05").hex("10").text("copies").hex("00 00")
        .hex("04").hex("23").text("printer-state").hex("00 04 00 00 00 03")
        .hex("03")
        .toArray();

    IppMessage message = IppDecoder.decode(bytes);

    assertEquals(List.of(0x01, 0x02, 0x02, 0x05, 0x04), message.groups().stream().map(IppGroup::tag).toList());
    assertEquals(List.of("job-id", "job-id"), message.names(IppTag.JOB_ATTRIBUTES));
    assertEquals(List.of(IppValue.enumValue(3)),
        message.attribute(IppTag.PRINTER_ATTRIBUTES, "printer-state").orElseThrow().values());
  }

  @Test
  void 知らないタグと読まない型の値はバイト列のまま持つ() {
    byte[] dateTime = {0x07, (byte) 0xEA, 0x0C, 0x0A, 0x09, 0x1E, 0x00, 0x00, '+', 0x09, 0x00};
    byte[] bytes = header()
        .hex("04")
        .hex("31").text("printer-current-time").hex("00 0b").raw(dateTime)
        .hex("5f").text("x-vendor-attribute").text("abc")
        .hex("7f").text("x-extended").hex("00 04 40 00 00 01")
        .hex("03")
        .toArray();

    IppMessage message = IppDecoder.decode(bytes);

    assertEquals(List.of(new IppValue.Raw(IppTag.DATE_TIME, dateTime)),
        message.attribute(IppTag.PRINTER_ATTRIBUTES, "printer-current-time").orElseThrow().values());
    assertEquals(List.of(new IppValue.Raw(0x5F, new byte[] {'a', 'b', 'c'})),
        message.attribute(IppTag.PRINTER_ATTRIBUTES, "x-vendor-attribute").orElseThrow().values());
    assertEquals(List.of(new IppValue.Raw(0x7F, new byte[] {0x40, 0, 0, 1})),
        message.attribute(IppTag.PRINTER_ATTRIBUTES, "x-extended").orElseThrow().values());
  }

  @Test
  void 属性の終わりまでの長さを返し_後ろの文書は読まない() {
    byte[] attributes = header().hex("03").toArray();
    byte[] document = {'%', 'P', 'D', 'F'};
    byte[] bytes = new TestBytes().raw(attributes).raw(document).toArray();

    IppDecoder.Decoded decoded = IppDecoder.decodePrefix(bytes);

    assertEquals(attributes.length, decoded.length());
    assertArrayEquals(document, Arrays.copyOfRange(bytes, decoded.length(), bytes.length));
  }

  @Test
  void 規則に合わない応答は_INVALID_RESPONSE_にする() {
    List<byte[]> broken = List.of(
        new TestBytes().hex("02 00 00 00 00 00 00 01 01").toArray(),                          // 属性の終わりがない
        new TestBytes().hex("02 00 00 00 00 00 00 01").hex("44").text("a").text("b").toArray(), // グループの前に属性
        new TestBytes().hex("02 00 00 00 00 00 00 01 00 03").toArray(),                       // 予約のタグ 0x00
        header().hex("04").hex("44 00 00").text("x").hex("03").toArray(),                   // 名前の空の属性が最初
        header().hex("21").text("copies").hex("00 03 00 00 01 03").toArray(),                // 整数が 3 バイト
        header().hex("22").text("flag").hex("00 01 02 03").toArray(),                       // 真偽値が 2
        header().hex("37").text("x").hex("00 00 03").toArray(),                             // コレクションの外の終わり
        header().hex("4a").text("x").text("y").hex("03").toArray(),                         // コレクションの外のメンバー名
        header().hex("34").text("c").hex("00 00").hex("44 00 00").text("v").toArray(),       // メンバー名の前の値
        header().hex("34").text("c").hex("00 00").hex("4a 00 00").text("m")
            .hex("37 00 00 00 00 03").toArray(),                                              // 値のないメンバー
        header().hex("34").text("c").hex("00 00").hex("4a 00 00").text("").toArray(),       // 空のメンバー名
        header().hex("34").text("c").hex("00 00").hex("44").text("named").text("v").toArray(), // メンバーに名前の欄
        header().hex("34").text("c").hex("00 00").hex("03").toArray());                      // 閉じないコレクション

    for (byte[] bytes : broken) {
      PrintException error = assertThrows(PrintException.class, () -> IppDecoder.decode(bytes));
      assertEquals(PrintException.Reason.INVALID_RESPONSE, error.reason());
    }
  }
}
