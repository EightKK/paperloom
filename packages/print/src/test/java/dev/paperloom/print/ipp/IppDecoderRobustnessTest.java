package dev.paperloom.print.ipp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import dev.paperloom.print.PrintException;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * 壊れた応答・悪意のある応答を読ませても、{@link PrintException}（INVALID_RESPONSE）か、読めた結果しか出ないこと。
 * 配列の外の読み取り・深い再帰・大きな配列の確保が起きないことを、途中で切った応答と書き換えた応答で確かめる。
 */
class IppDecoderRobustnessTest {

  /** 書き換えた応答を作る数。乱数の種は固定して、毎回同じ入力で確かめる。 */
  static final int CORRUPTED_VARIANTS = 5_000;

  static final long SEED = 20261210L;

  /** 型・グループ・入れ子のコレクション・帯域外の値をひととおり含む、正しい応答。 */
  static byte[] validResponse() {
    return IppDecoderTest.header()
        .hex("35").text("status-message").hex("00 0a").text("en").text("ok!!")
        .hex("02")
        .hex("21").text("job-id").hex("00 04 00 00 00 2a")
        .hex("23").text("job-state").hex("00 04 00 00 00 05")
        .hex("44").text("job-state-reasons").text("job-printing").hex("44 00 00").text("job-incoming")
        .hex("04")
        .hex("22").text("printer-is-accepting-jobs").hex("00 01 01")
        .hex("34").text("media-col-ready").hex("00 00")
        .hex("4a 00 00").text("media-size").hex("34 00 00 00 00")
        .hex("4a 00 00").text("x-dimension").hex("21 00 00 00 04 00 00 52 08")
        .hex("37 00 00 00 00")
        .hex("37 00 00 00 00")
        .hex("31").text("printer-current-time").hex("00 0b 07 ea 0c 0a 09 1e 00 00 2b 09 00")
        .hex("05").hex("10").text("sides").hex("00 00")
        .hex("03")
        .toArray();
  }

  @Test
  void 正しい応答はそのまま読める() {
    IppDecoder.decode(validResponse());
  }

  @Test
  void 途中で切れた応答はどこで切れても_INVALID_RESPONSE_になる() {
    byte[] valid = validResponse();
    for (int length = 0; length < valid.length; length++) {
      byte[] prefix = Arrays.copyOf(valid, length);
      PrintException error = assertThrows(PrintException.class, () -> IppDecoder.decode(prefix), "長さ " + length);
      assertEquals(PrintException.Reason.INVALID_RESPONSE, error.reason());
    }
  }

  @Test
  void 長さの欄が残りより大きい応答は配列を確保せずに断る() {
    byte[] hugeName = IppDecoderTest.header().hex("44 ff ff").raw(new byte[100]).toArray();
    byte[] hugeValue = IppDecoderTest.header().hex("44").text("x").hex("ff ff").raw(new byte[100]).toArray();
    byte[] hugeLanguage = IppDecoderTest.header().hex("35").text("x").hex("00 04 ff ff 00 00").hex("03").toArray();

    for (byte[] bytes : new byte[][] {hugeName, hugeValue, hugeLanguage}) {
      assertInvalid(bytes);
    }
  }

  @Test
  void 終わりのない入れ子のコレクションは深さの上限で断る() {
    TestBytes bytes = IppDecoderTest.header().hex("34").text("c").hex("00 00");
    for (int depth = 0; depth < 100_000; depth++) {
      bytes.hex("4a 00 00").text("m").hex("34 00 00 00 00");
    }
    assertInvalid(bytes.toArray());
  }

  @Test
  void 上限までの入れ子は読める() {
    TestBytes bytes = IppDecoderTest.header().hex("04").hex("34").text("c").hex("00 00");
    for (int depth = 1; depth < IppDecoder.MAX_COLLECTION_DEPTH; depth++) {
      bytes.hex("4a 00 00").text("m").hex("34 00 00 00 00");
    }
    for (int depth = 0; depth < IppDecoder.MAX_COLLECTION_DEPTH; depth++) {
      bytes.hex("37 00 00 00 00");
    }
    IppDecoder.decode(bytes.hex("03").toArray());
  }

  @Test
  void バイトを書き換えた応答からは読めた結果か_INVALID_RESPONSE_しか出ない() {
    byte[] valid = validResponse();
    Random random = new Random(SEED);
    for (int variant = 0; variant < CORRUPTED_VARIANTS; variant++) {
      byte[] corrupted = valid.clone();
      int changes = 1 + random.nextInt(4);
      for (int change = 0; change < changes; change++) {
        corrupted[random.nextInt(corrupted.length)] = (byte) random.nextInt(256);
      }
      decodeOrInvalid(corrupted, variant);
    }
  }

  private static void decodeOrInvalid(byte[] bytes, int variant) {
    try {
      IppDecoder.decode(bytes);
    } catch (PrintException error) {
      assertEquals(PrintException.Reason.INVALID_RESPONSE, error.reason(), "書き換え " + variant);
    } catch (RuntimeException | Error error) {
      fail("書き換え " + variant + " で想定しない例外：" + error, error);
    }
  }

  private static void assertInvalid(byte[] bytes) {
    PrintException error = assertThrows(PrintException.class, () -> IppDecoder.decode(bytes));
    assertEquals(PrintException.Reason.INVALID_RESPONSE, error.reason());
  }
}
