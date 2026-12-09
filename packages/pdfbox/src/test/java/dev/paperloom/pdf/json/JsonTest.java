package dev.paperloom.pdf.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * JSON の読み込み。1つの値の後ろに別の値が続くものは、JSON として読まない。
 * 先頭の値だけを読むと、つなげた印字データの後ろの件を黙って捨てて、足りない PDF を作ってしまう。
 */
class JsonTest {

  @Test
  void 値の後ろに別の値が続く文字列は読まない() {
    assertThrows(IllegalArgumentException.class, () -> Json.parse("[{}] [{}]"));
  }

  @Test
  void 値の後ろに別の値が続くファイルは読まない(@TempDir Path directory) throws IOException {
    Path file = directory.resolve("data.json");
    Files.writeString(file, "[{\"values\":{}}]\n[{\"values\":{}}]\n");
    assertThrows(UncheckedIOException.class, () -> Json.read(file));
  }

  @Test
  void 深い入れ子も例外にせずに読む() {
    // 入れ子の深さは帳票定義の検証（schema.invalid）で知らせる。読み込みで失敗すると、ブラウザ（JSON.parse）では
    // 検証の結果になる定義が、Java では読み込みの例外になってしまう。
    int depth = 100_000;
    Object parsed = Json.parse("[".repeat(depth) + "]".repeat(depth));
    int levels = 0;
    for (Object node = parsed; node instanceof List<?> list; node = list.isEmpty() ? null : list.get(0)) {
      levels++;
    }
    assertEquals(depth, levels);
  }

  @Test
  void 数と文字と真偽値と_null_を読み込んだままの形にする() {
    Map<?, ?> parsed = (Map<?, ?>) Json.parse(
        "{\"int\":1,\"long\":12345678901,\"big\":123456789012345678901234567890,\"double\":1.5,"
            + "\"exp\":1e21,\"text\":\"あ\",\"yes\":true,\"none\":null,\"list\":[1,{\"a\":[]}],\"dup\":1,\"dup\":2}");
    assertEquals(Integer.valueOf(1), parsed.get("int"));
    assertEquals(Long.valueOf(12345678901L), parsed.get("long"));
    assertEquals(new BigInteger("123456789012345678901234567890"), parsed.get("big"));
    assertEquals(Double.valueOf(1.5), parsed.get("double"));
    assertEquals(Double.valueOf(1e21), parsed.get("exp"));
    assertEquals("あ", parsed.get("text"));
    assertEquals(Boolean.TRUE, parsed.get("yes"));
    assertEquals(true, parsed.containsKey("none"));
    assertEquals(null, parsed.get("none"));
    assertEquals(List.of(1, Map.of("a", List.of())), parsed.get("list"));
    // 同じ名前が2回あれば、後の値にする（JSON.parse と同じ）。
    assertEquals(2, parsed.get("dup"));
    assertEquals(List.of("int", "long", "big", "double", "exp", "text", "yes", "none", "list", "dup"), List.copyOf(parsed.keySet()));
  }

  @Test
  void 空の文字列と壊れた_JSON_は読まない() {
    assertThrows(IllegalArgumentException.class, () -> Json.parse(""));
    assertThrows(IllegalArgumentException.class, () -> Json.parse("[1,"));
    assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":}"));
  }

  @Test
  void 値の後ろの空白と改行は読み飛ばす(@TempDir Path directory) throws IOException {
    assertEquals(List.of(Map.of()), Json.parse("[{}]\n  "));
    Path file = directory.resolve("data.json");
    Files.writeString(file, "[{}]\r\n\r\n");
    assertEquals(List.of(Map.of()), Json.read(file));
  }

  @Test
  void int_の範囲を超える整数は黙って丸めずに例外にする() {
    JsonObject object = JsonObject.of(Json.parse("{\"ok\":2147483647,\"over\":4294967297,\"under\":-2147483649}"));
    assertEquals(Integer.MAX_VALUE, object.integer("ok", 0));
    assertEquals(7, object.integer("none", 7));
    assertThrows(IllegalArgumentException.class, () -> object.integer("over", 0));
    assertThrows(IllegalArgumentException.class, () -> object.integer("under", 0));
  }
}
