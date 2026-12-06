package dev.paperloom.pdf.values;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.chrono.JapaneseDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoField;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 日付（YYYY-MM-DD）を、書式の pattern に従って文字にする。core の values/format-date.ts と同じ規則
 * （YYYY-MM-DD の読み方は values/iso-date.ts と同じ）。
 *
 * <table>
 *   <tr><th>記号</th><th>意味</th><th>ja</th><th>en</th></tr>
 *   <tr><td>yyyy・yy</td><td>年（4桁・2桁）。和暦なら yyyy は「令和8」（最初の年は「令和元」）</td><td>2026</td><td>2026</td></tr>
 *   <tr><td>MMMM・MMM</td><td>月の名前</td><td>12月</td><td>December・Dec</td></tr>
 *   <tr><td>MM・M</td><td>月</td><td>12</td><td>12</td></tr>
 *   <tr><td>dd・d</td><td>日</td><td>04・4</td><td>04・4</td></tr>
 *   <tr><td>EEEE・EEE</td><td>曜日</td><td>金曜日・金</td><td>Friday・Fri</td></tr>
 * </table>
 */
public final class DateFormatter {

  private static final Pattern ISO_DATE = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$");
  private static final Pattern TOKENS = Pattern.compile("yyyy|yy|MMMM|MMM|MM|M|dd|d|EEEE|EEE");

  /**
   * 和暦にする最初の日（明治6年1月1日）。この日に太陽暦に改めたので、それより前の日付は元号の年と1対1に
   * 対応しない。core（Intl）は旧暦の元号を出し、java.time は扱えないので、両方とも西暦で書くことにそろえる。
   */
  private static final LocalDate FIRST_JAPANESE_CALENDAR_DATE = LocalDate.of(1873, 1, 1);

  private DateFormatter() {}

  /** 日付を文字にする。YYYY-MM-DD として読めない値はそのまま返す。 */
  public static String format(String value, JsonObject format) {
    LocalDate date = parseIsoDate(value);
    if (date == null) {
      return value;
    }
    Locale locale = "en".equals(format.string("locale", Defaults.DATE_LOCALE)) ? Locale.US : Locale.JAPAN;
    boolean japanese = "japanese".equals(format.string("calendar", Defaults.DATE_CALENDAR));
    Matcher matcher = TOKENS.matcher(format.string("pattern"));
    StringBuilder result = new StringBuilder();
    while (matcher.find()) {
      String text = tokenText(matcher.group(), date, locale, japanese);
      matcher.appendReplacement(result, Matcher.quoteReplacement(text));
    }
    matcher.appendTail(result);
    return result.toString();
  }

  /** YYYY-MM-DD を日付にする。存在しない日付（2月30日など）は null。 */
  public static LocalDate parseIsoDate(String text) {
    Matcher matcher = ISO_DATE.matcher(text);
    if (!matcher.matches()) {
      return null;
    }
    try {
      return LocalDate.of(
          Integer.parseInt(matcher.group(1)),
          Integer.parseInt(matcher.group(2)),
          Integer.parseInt(matcher.group(3)));
    } catch (DateTimeException error) {
      return null;
    }
  }

  private static String tokenText(String token, LocalDate date, Locale locale, boolean japanese) {
    return switch (token) {
      case "yyyy" -> japanese ? japaneseEraYear(date) : westernYear(date);
      // 数字は既定のロケールで変わらないよう Locale.ROOT で書く（アラビア語の環境ではアラビア・インド数字になる）。
      case "yy" -> String.format(Locale.ROOT, "%02d", Math.floorMod(date.getYear(), 100));
      case "MMMM" -> DateTimeFormatter.ofPattern("MMMM", locale).format(date);
      case "MMM" -> DateTimeFormatter.ofPattern("MMM", locale).format(date);
      case "MM" -> String.format(Locale.ROOT, "%02d", date.getMonthValue());
      case "M" -> String.valueOf(date.getMonthValue());
      case "dd" -> String.format(Locale.ROOT, "%02d", date.getDayOfMonth());
      case "EEEE" -> date.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
      case "EEE" -> date.getDayOfWeek().getDisplayName(TextStyle.SHORT, locale);
      default -> String.valueOf(date.getDayOfMonth());
    };
  }

  /** 西暦の年。ISO 8601 と同じく4桁にそろえる（99年は 0099）。 */
  private static String westernYear(LocalDate date) {
    return String.format(Locale.ROOT, "%04d", date.getYear());
  }

  /** 元号と年（例：令和8）。元号の最初の年は「元」と書く（令和元）。明治6年より前の日付は西暦にする。 */
  private static String japaneseEraYear(LocalDate date) {
    if (date.isBefore(FIRST_JAPANESE_CALENDAR_DATE)) {
      return westernYear(date);
    }
    JapaneseDate japaneseDate = JapaneseDate.from(date);
    String era = japaneseDate.getEra().getDisplayName(TextStyle.FULL, Locale.JAPAN);
    int year = japaneseDate.get(ChronoField.YEAR_OF_ERA);
    return era + (year == 1 ? "元" : String.valueOf(year));
  }
}
