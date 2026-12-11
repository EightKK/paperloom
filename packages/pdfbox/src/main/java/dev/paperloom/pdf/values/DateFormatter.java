package dev.paperloom.pdf.values;

import dev.paperloom.pdf.definition.Defaults;
import dev.paperloom.pdf.json.JsonObject;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.chrono.JapaneseDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoField;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 日付（YYYY-MM-DD）、日時（YYYY-MM-DDTHH:mm・YYYY-MM-DDTHH:mm:ss）と時刻（HH:mm・HH:mm:ss）を、書式の
 * pattern に従って文字にする。core の values/format-date.ts と同じ規則（値の読み方は values/iso-date.ts と同じ）。
 * 時刻の値では、日付のトークンは置き換えず、そのままの文字にする。時刻のトークンが1つもない書式では、値をそのまま
 * 返す（書式の文字だけが出て値が消えないように）。
 *
 * <table>
 *   <tr><th>記号</th><th>意味</th><th>ja</th><th>en</th></tr>
 *   <tr><td>yyyy・yy</td><td>年（4桁・2桁）。和暦なら yyyy は「令和8」（最初の年は「令和元」）</td><td>2026</td><td>2026</td></tr>
 *   <tr><td>MMMM・MMM</td><td>月の名前</td><td>12月</td><td>December・Dec</td></tr>
 *   <tr><td>MM・M</td><td>月</td><td>12</td><td>12</td></tr>
 *   <tr><td>dd・d</td><td>日</td><td>04・4</td><td>04・4</td></tr>
 *   <tr><td>EEEE・EEE</td><td>曜日</td><td>金曜日・金</td><td>Friday・Fri</td></tr>
 *   <tr><td>HH・H</td><td>時（24時間）。日時・時刻の値だけ</td><td>09・9</td><td>09・9</td></tr>
 *   <tr><td>hh・h</td><td>時（12時間。0時と12時は 12）。日時・時刻の値だけ</td><td>09・9</td><td>09・9</td></tr>
 *   <tr><td>mm・m</td><td>分。日時・時刻の値だけ</td><td>05・5</td><td>05・5</td></tr>
 *   <tr><td>ss</td><td>秒。日時・時刻の値だけ</td><td>00</td><td>00</td></tr>
 *   <tr><td>a</td><td>午前・午後。日時・時刻の値だけ</td><td>午前</td><td>AM</td></tr>
 * </table>
 */
public final class DateFormatter {

  private static final Pattern ISO_DATE = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$");
  private static final Pattern DATE_TOKENS = Pattern.compile("yyyy|yy|MMMM|MMM|MM|M|dd|d|EEEE|EEE");

  /**
   * 日時の値に使うトークン。時刻のトークンは日時の値にだけ当て、日付の値ではそのままの文字にする
   * （今までの日付の書式に書かれた h・m・a などの文字を変えないため）。
   */
  private static final Pattern DATE_TIME_TOKENS =
      Pattern.compile("yyyy|yy|MMMM|MMM|MM|M|dd|d|EEEE|EEE|HH|H|hh|h|mm|m|ss|a");

  /** 時刻の値に使うトークン。 */
  private static final Pattern TIME_ONLY_TOKENS = Pattern.compile("HH|H|hh|h|mm|m|ss|a");

  /**
   * 書式が時刻を書くか（HH・H・hh・mm・ss のどれかがある）。1文字の h・m と a は見ない（日付の書式では今まで
   * 文字のまま出していたので、警告にすると正しい書式まで知らせてしまうため。core と同じ）。
   */
  private static final Pattern TIME_TOKENS = Pattern.compile("H|hh|mm|ss");

  /** 書式が日付を書くか（yyyy・yy・M・d・EEE のどれかがある）。M と d は1文字でも日付を書くつもりと見なす。 */
  private static final Pattern DATE_PART_TOKENS = Pattern.compile("yy|M|d|EEE");

  /** 時差を付けない時刻。秒は省いてもよい。 */
  private static final Pattern ISO_TIME = Pattern.compile("^(\\d{2}):(\\d{2})(?::(\\d{2}))?$");

  /** 時差を付けない日時。秒は省いてもよい。 */
  private static final Pattern ISO_DATE_TIME =
      Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})T(\\d{2}:\\d{2}(?::\\d{2})?)$");

  /**
   * 和暦にする最初の日（明治6年1月1日）。この日に太陽暦に改めたので、それより前の日付は元号の年と1対1に
   * 対応しない。core（Intl）は旧暦の元号を出し、java.time は扱えないので、両方とも西暦で書くことにそろえる。
   */
  private static final LocalDate FIRST_JAPANESE_CALENDAR_DATE = LocalDate.of(1873, 1, 1);

  private DateFormatter() {}

  /** 日付・日時・時刻を文字にする。YYYY-MM-DD・YYYY-MM-DDTHH:mm[:ss]・HH:mm[:ss] として読めない値はそのまま返す。 */
  public static String format(String value, JsonObject format) {
    Locale locale = "en".equals(format.string("locale", Defaults.DATE_LOCALE)) ? Locale.US : Locale.JAPAN;
    boolean japanese = "japanese".equals(format.string("calendar", Defaults.DATE_CALENDAR));
    LocalDate date = parseIsoDate(value);
    if (date != null) {
      return replace(DATE_TOKENS, format.string("pattern"), token -> tokenText(token, date, locale, japanese));
    }
    LocalDateTime dateTime = parseIsoDateTime(value);
    if (dateTime == null) {
      LocalTime time = parseIsoTime(value);
      if (time == null || !TIME_ONLY_TOKENS.matcher(format.string("pattern")).find()) {
        return value;
      }
      return replace(TIME_ONLY_TOKENS, format.string("pattern"), token -> timeTokenText(token, time, locale));
    }
    return replace(
        DATE_TIME_TOKENS,
        format.string("pattern"),
        token -> {
          String time = timeTokenText(token, dateTime.toLocalTime(), locale);
          return time != null ? time : tokenText(token, dateTime.toLocalDate(), locale, japanese);
        });
  }

  /** 書式が時刻（HH・H・hh・mm・ss）を書くか。日付の値に時刻の書式を当てていないかの検証に使う。 */
  public static boolean hasTimeTokens(String pattern) {
    return TIME_TOKENS.matcher(pattern).find();
  }

  /** 書式が日付（yyyy・yy・M・d・EEE）を書くか。時刻の値に日付の書式を当てていないかの検証に使う。 */
  public static boolean hasDateTokens(String pattern) {
    return DATE_PART_TOKENS.matcher(pattern).find();
  }

  private static String replace(Pattern tokens, String pattern, java.util.function.UnaryOperator<String> text) {
    Matcher matcher = tokens.matcher(pattern);
    StringBuilder result = new StringBuilder();
    while (matcher.find()) {
      matcher.appendReplacement(result, Matcher.quoteReplacement(text.apply(matcher.group())));
    }
    matcher.appendTail(result);
    return result.toString();
  }

  /**
   * YYYY-MM-DDTHH:mm か YYYY-MM-DDTHH:mm:ss を日時にする。存在しない日付・時刻（24時・60分・60秒など）と、
   * 時差（Z・+09:00）の付いた値は null。
   */
  public static LocalDateTime parseIsoDateTime(String text) {
    Matcher matcher = ISO_DATE_TIME.matcher(text);
    if (!matcher.matches()) {
      return null;
    }
    LocalDate date = parseIsoDate(matcher.group(1));
    LocalTime time = parseIsoTime(matcher.group(2));
    return date == null || time == null ? null : LocalDateTime.of(date, time);
  }

  /** HH:mm か HH:mm:ss を時刻にする。存在しない時刻（24時・60分・60秒など）は null。 */
  public static LocalTime parseIsoTime(String text) {
    Matcher matcher = ISO_TIME.matcher(text);
    if (!matcher.matches()) {
      return null;
    }
    try {
      return LocalTime.of(
          Integer.parseInt(matcher.group(1)),
          Integer.parseInt(matcher.group(2)),
          matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3)));
    } catch (DateTimeException error) {
      return null;
    }
  }

  /**
   * 時刻のトークンの文字。時刻のトークンでなければ null（日付のトークン）。午前・午後は、版によって変わらない
   * よう表で持つ（core と同じ）。
   */
  private static String timeTokenText(String token, LocalTime time, Locale locale) {
    int twelveHour = time.getHour() % 12 == 0 ? 12 : time.getHour() % 12;
    boolean english = Locale.US.equals(locale);
    return switch (token) {
      case "HH" -> String.format(Locale.ROOT, "%02d", time.getHour());
      case "H" -> String.valueOf(time.getHour());
      case "hh" -> String.format(Locale.ROOT, "%02d", twelveHour);
      case "h" -> String.valueOf(twelveHour);
      case "mm" -> String.format(Locale.ROOT, "%02d", time.getMinute());
      case "m" -> String.valueOf(time.getMinute());
      case "ss" -> String.format(Locale.ROOT, "%02d", time.getSecond());
      case "a" -> time.getHour() < 12 ? (english ? "AM" : "午前") : (english ? "PM" : "午後");
      default -> null;
    };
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
