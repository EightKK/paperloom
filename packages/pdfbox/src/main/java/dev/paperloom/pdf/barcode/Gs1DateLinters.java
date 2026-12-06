package dev.paperloom.pdf.barcode;

import static dev.paperloom.pdf.barcode.Gs1Linter.ok;
import static dev.paperloom.pdf.barcode.Gs1Linter.problem;

import java.util.Optional;

/**
 * GS1 の日付と時刻の検査。BWIPP の lintyymmd0・lintyymmdd・lintyyyymmdd・linthh・lintmi・lintss・linthhmi を
 * 書き写したもの。値はどれも数字だけ（文字の集合の検査を先に通っている）。
 */
final class Gs1DateLinters {

  /** 月ごとの日数。2月はうるう年かどうかで決める。 */
  private static final int[] DAYS_IN_MONTH = {31, -1, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
  /**
   * 2桁の年を4桁にするときの基準。BWIPP と同じく、(年 − 21) が 51 以上なら 1900 年代、それ以外は 2000 年代とする
   * （BWIPP はこの 21 を年ごとに更新する。bwip-js を上げて変わったら合わせる）。
   */
  private static final int CENTURY_PIVOT = 21;
  private static final int LAST_HOUR = 23;
  private static final int LAST_MINUTE = 59;

  private Gs1DateLinters() {}

  /** YYMMDD。日は 00（月の中の日を決めない）でもよい。 */
  static Optional<String> yymmd0(String value) {
    if (value.length() != 6) {
      return problem("日付は YYMMDD の6桁で書いてください");
    }
    return yyyymmd0(String.valueOf(fullYear(number(value, 0, 2))) + value.substring(2));
  }

  /** YYMMDD。日は 01 から。 */
  static Optional<String> yymmdd(String value) {
    if (value.length() != 6) {
      return problem("日付は YYMMDD の6桁で書いてください");
    }
    if (number(value, 4, 6) < 1) {
      return problem("日が 00 です");
    }
    return yymmd0(value);
  }

  /** YYYYMMDD。日は 01 から。 */
  static Optional<String> yyyymmdd(String value) {
    if (value.length() != 8) {
      return problem("日付は YYYYMMDD の8桁で書いてください");
    }
    if (number(value, 6, 8) < 1) {
      return problem("日が 00 です");
    }
    return yyyymmd0(value);
  }

  static Optional<String> hh(String value) {
    return number(value, 0, 2) > LAST_HOUR ? problem("時が 00〜23 ではありません") : ok();
  }

  static Optional<String> mi(String value) {
    return number(value, 0, 2) > LAST_MINUTE ? problem("分が 00〜59 ではありません") : ok();
  }

  static Optional<String> ss(String value) {
    return number(value, 0, 2) > LAST_MINUTE ? problem("秒が 00〜59 ではありません") : ok();
  }

  /** HHMI（時と分）。 */
  static Optional<String> hhmi(String value) {
    Optional<String> hour = hh(value);
    return hour.isPresent() ? hour : mi(value.substring(2));
  }

  /** 年と月から、その月の日数。月が 1〜12 でなければ -1。 */
  static int daysInMonth(int year, int month) {
    if (month < 1 || month > 12) {
      return -1;
    }
    if (month == 2) {
      return isLeapYear(year) ? 29 : 28;
    }
    return DAYS_IN_MONTH[month - 1];
  }

  /** 2桁の年を4桁にする。 */
  static int fullYear(int twoDigitYear) {
    int offset = twoDigitYear - CENTURY_PIVOT;
    if (offset >= 51) {
      return 1900 + twoDigitYear;
    }
    return offset <= -50 ? 2100 + twoDigitYear : 2000 + twoDigitYear;
  }

  /** 文字列の一部を数にする（数字だけであることは確かめてある）。 */
  static int number(String value, int start, int end) {
    return Integer.parseInt(value.substring(start, end));
  }

  /** YYYYMMDD。日は 00 でもよい。 */
  private static Optional<String> yyyymmd0(String value) {
    int days = daysInMonth(number(value, 0, 4), number(value, 4, 6));
    if (days < 0) {
      return problem("月が 01〜12 ではありません");
    }
    return number(value, 6, 8) > days ? problem("日がその月の日数を超えています") : ok();
  }

  private static boolean isLeapYear(int year) {
    return year % 400 == 0 || year % 4 == 0 && year % 100 != 0;
  }
}
