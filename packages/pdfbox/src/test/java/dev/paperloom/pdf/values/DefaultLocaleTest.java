package dev.paperloom.pdf.values;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.json.Json;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 既定のロケール（サーバの OS の言語）で、帳票の文字が変わらないこと。String.format は既定のロケールの数字
 * （アラビア語ならアラビア・インド数字）と小数点（ドイツ語なら「,」）を使っていた。
 */
class DefaultLocaleTest {

  private static final Locale ORIGINAL = Locale.getDefault();

  @AfterEach
  void restore() {
    Locale.setDefault(ORIGINAL);
  }

  @Test
  void 日付の数字は既定のロケールで変わらない() {
    Locale.setDefault(Locale.forLanguageTag("ar-EG"));
    assertEquals(
        "26/12/04 2026", DateFormatter.format("2026-12-04", Json.parseObject("{\"type\":\"date\",\"pattern\":\"yy/MM/dd yyyy\"}")));
  }

  @ParameterizedTest
  @CsvSource({
    // 期待値は JavaScript の toFixed の結果（倍精度の数そのものを丸め、ちょうど中間なら大きいほう）。
    "12.45, 1, 12.4",
    "2.25, 1, 2.3",
    "1.005, 2, 1.00",
    "0.05, 1, 0.1",
    "0.35, 1, 0.3",
    "-0.04, 1, -0.0",
    "-0.0, 1, 0.0",
    "123.456, 1, 123.5",
    "1e21, 1, 1e+21",
  })
  void 小数の桁をそろえた数は_JavaScript_の_toFixed_と同じ(double value, int digits, String expected) {
    Locale.setDefault(Locale.GERMANY);
    assertEquals(expected, ScalarValues.toFixed(value, digits));
  }
}
