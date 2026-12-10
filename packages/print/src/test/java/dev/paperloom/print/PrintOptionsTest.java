package dev.paperloom.print;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 印刷の指定。 */
class PrintOptionsTest {

  @Test
  void 既定は何も指定せず_名前は既定の名前() {
    PrintOptions options = PrintOptions.DEFAULT;
    assertTrue(options.specified().isEmpty());
    assertTrue(options.copies().isEmpty());
    assertTrue(options.sides().isEmpty());
    assertTrue(options.colorMode().isEmpty());
    assertTrue(options.scaling().isEmpty());
    assertTrue(options.mediaName().isEmpty());
    assertTrue(options.mediaSize().isEmpty());
    assertTrue(options.mediaSource().isEmpty());
    assertFalse(options.strict());
    assertEquals("Paperloom", options.jobName());
    assertEquals("paperloom", options.userName());
  }

  @Test
  void 指定した項目の名前が分かる() {
    PrintOptions options =
        PrintOptions.builder()
            .copies(2)
            .sides(PrintOptions.Sides.ONE_SIDED)
            .colorMode(PrintOptions.ColorMode.COLOR)
            .scaling(PrintOptions.Scaling.FIT)
            .mediaSizeMm(100, 150)
            .mediaSource("tray-1")
            .build();
    assertEquals(List.of("copies", "sides", "colorMode", "scaling", "mediaSizeMm", "mediaSource"), options.specified());
    assertEquals(List.of("mediaName"), PrintOptions.builder().mediaName("iso_a4_210x297mm").build().specified());
  }

  @Test
  void ジョブの名前と利用者の名前と_strict_は指定した項目に含めない() {
    PrintOptions options = PrintOptions.builder().jobName("a").userName("b").strict(true).build();
    assertTrue(options.specified().isEmpty());
    assertTrue(options.strict());
  }

  @Test
  void 部数は1から999() {
    assertEquals(1, PrintOptions.builder().copies(1).build().copies().orElseThrow());
    assertEquals(999, PrintOptions.builder().copies(999).build().copies().orElseThrow());
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().copies(0));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().copies(1000));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().copies(-1));
  }

  @Test
  void 用紙の大きさは正で上限以下() {
    PrintOptions options = PrintOptions.builder().mediaSizeMm(10_000, 0.5).build();
    assertEquals(new PrintOptions.MediaSize(10_000, 0.5), options.mediaSize().orElseThrow());
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSizeMm(0, 100));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSizeMm(100, -1));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSizeMm(Double.NaN, 100));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSizeMm(100, Double.NaN));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSizeMm(10_001, 100));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSizeMm(Double.POSITIVE_INFINITY, 100));
  }

  @Test
  void 送る単位の_1_100_mm_で_0_になる大きさは断る() {
    // IPP では 1/100 mm の整数に丸めて送り、PWG 5100.7 は 1 以上を求める。
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSizeMm(0.004, 40));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSizeMm(40, 0.0049));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSizeMm(Double.MIN_VALUE, 40));
    assertEquals(new PrintOptions.MediaSize(0.005, 0.01),
        PrintOptions.builder().mediaSizeMm(0.005, 0.01).build().mediaSize().orElseThrow());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "tray 1", "tray\n1", "トレイ", "a/b", "a;b"})
  void keywordに使えない文字は断る(String value) {
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaName(value));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSource(value));
  }

  @Test
  void keywordがnullなら断る() {
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaName(null));
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSource(null));
  }

  @Test
  void keywordは長さの上限がある() {
    assertEquals("a".repeat(255), PrintOptions.builder().mediaSource("a".repeat(255)).build().mediaSource().orElseThrow());
    assertThrows(IllegalArgumentException.class, () -> PrintOptions.builder().mediaSource("a".repeat(256)));
  }

  @Test
  void 用紙の名前は大きさや給紙口と一緒に指定できない() {
    assertThrows(
        IllegalArgumentException.class,
        () -> PrintOptions.builder().mediaName("iso_a4_210x297mm").mediaSizeMm(210, 297).build());
    assertThrows(
        IllegalArgumentException.class,
        () -> PrintOptions.builder().mediaName("iso_a4_210x297mm").mediaSource("tray-1").build());
    PrintOptions sizeAndSource = PrintOptions.builder().mediaSizeMm(210, 297).mediaSource("tray-1").build();
    assertEquals(List.of("mediaSizeMm", "mediaSource"), sizeAndSource.specified());
  }

  @Test
  void 名前の制御文字は空白になり_前後の空白は取る() {
    PrintOptions options = PrintOptions.builder().jobName("a\nb\r\tc\u0000d").userName("  x\ny  ").build();
    assertEquals("a b  c d", options.jobName());
    assertEquals("x y", options.userName());
  }

  @Test
  void 空の名前は既定の名前に戻る() {
    PrintOptions options = PrintOptions.builder().jobName(" \n ").userName("").build();
    assertEquals("Paperloom", options.jobName());
    assertEquals("paperloom", options.userName());
    assertEquals("Paperloom", PrintOptions.builder().jobName(null).build().jobName());
  }

  @Test
  void キーワードは_IPP_の値() {
    // プリンタへはこの文字列がそのまま届くので、すべての値を RFC 8011・PWG 5100 の綴りと突き合わせる。
    assertEquals(
        Map.of(
            PrintOptions.Sides.ONE_SIDED, "one-sided",
            PrintOptions.Sides.TWO_SIDED_LONG_EDGE, "two-sided-long-edge",
            PrintOptions.Sides.TWO_SIDED_SHORT_EDGE, "two-sided-short-edge"),
        keywords(PrintOptions.Sides.values(), PrintOptions.Sides::keyword));
    assertEquals(
        Map.of(
            PrintOptions.ColorMode.AUTO, "auto",
            PrintOptions.ColorMode.COLOR, "color",
            PrintOptions.ColorMode.MONOCHROME, "monochrome"),
        keywords(PrintOptions.ColorMode.values(), PrintOptions.ColorMode::keyword));
    assertEquals(
        Map.of(
            PrintOptions.Scaling.ACTUAL_SIZE, "none",
            PrintOptions.Scaling.FIT, "fit",
            PrintOptions.Scaling.AUTO, "auto"),
        keywords(PrintOptions.Scaling.values(), PrintOptions.Scaling::keyword));
  }

  private static <T> Map<T, String> keywords(T[] values, Function<T, String> keywordOf) {
    Map<T, String> keywords = new HashMap<>();
    for (T value : values) {
      keywords.put(value, keywordOf.apply(value));
    }
    return keywords;
  }
}
