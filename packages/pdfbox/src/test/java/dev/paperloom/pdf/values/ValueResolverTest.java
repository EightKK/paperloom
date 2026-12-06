package dev.paperloom.pdf.values;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 参照の値の取り出し。参照の文法は検証と同じ FieldReference で読むので、文法に合わない参照は値なしになる
 * （core の resolveFieldValue と同じ。検証では reference.invalid_syntax）。
 */
class ValueResolverTest {

  private static final Map<String, Object> ROW = Map.of("a-b", 5, "amount", 7);
  private static final RenderScope SCOPE =
      new RenderScope(
          Map.of("name", "値"),
          Map.of("lines", List.of(ROW), "a-b", List.of(ROW)),
          Map.of("label", "文言"),
          new RenderScope.RecordPosition(1, 1),
          new RenderScope.PageScope(1, 1, "lines", List.of(ROW), 0),
          null);

  @Test
  void 文法に合う参照の値を取り出す() {
    assertEquals("値", ValueResolver.resolve("name", SCOPE));
    assertEquals("文言", ValueResolver.resolve("$text.label", SCOPE));
    assertEquals(1, ValueResolver.resolve("$list.lines.count", SCOPE));
    assertEquals(7.0, ValueResolver.resolve("$page.sum.amount", SCOPE));
  }

  @ParameterizedTest
  @ValueSource(strings = {"$page.sum.a-b", "$page.carriedSum.a-b", "$list.a-b.count", "$list.lines.sum.a-b", "$text.1a", "1a"})
  void 文法に合わない参照は値なし(String reference) {
    assertNull(ValueResolver.resolve(reference, SCOPE));
  }

  @Test
  void 見出しの文言は書き方が合うときだけ_texts_から引く() {
    Map<String, String> texts = Map.of("label", "数量");
    assertEquals("数量", ValueResolver.resolveLabel("$text.label", texts));
    assertEquals("", ValueResolver.resolveLabel("$text.missing", texts));
    assertEquals("$text.a.b", ValueResolver.resolveLabel("$text.a.b", texts));
    assertEquals("数量（個）", ValueResolver.resolveLabel("数量（個）", texts));
  }
}
