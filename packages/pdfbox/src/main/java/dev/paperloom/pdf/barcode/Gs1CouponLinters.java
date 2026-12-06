package dev.paperloom.pdf.barcode;

import static dev.paperloom.pdf.barcode.Gs1Linter.ok;
import static dev.paperloom.pdf.barcode.Gs1Linter.problem;

import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/**
 * 北米のクーポン（AI 8110）と紙でないクーポン（AI 8112）の検査。BWIPP の lintcouponcode・lintcouponposoffer を
 * 書き写したもの。データは「桁数の指示（1桁）と、その桁数の値」などの項目を順に並べたものなので、先頭から読み進め、
 * 足りない・範囲外のところで止める。
 */
final class Gs1CouponLinters {

  /** 事業者コードなどの最小の桁数。桁数の指示に足して実際の桁数にする。 */
  private static final int PREFIX_BASE_LENGTH = 6;
  private static final int OFFER_CODE_LENGTH = 6;
  private static final int FAMILY_CODE_LENGTH = 3;
  private static final int DATE_LENGTH = 6;
  /** 2つ目・3つ目の事業者コードの桁数の指示で、「1つ目と同じ（書かない）」を表す値。 */
  private static final int SAME_PREFIX = 9;

  private Gs1CouponLinters() {}

  /** lintcouponcode */
  static Optional<String> couponCode(String value) {
    return read(value, Gs1CouponLinters::readCouponCode);
  }

  /** lintcouponposoffer */
  static Optional<String> positiveOffer(String value) {
    return read(value, Gs1CouponLinters::readPositiveOffer);
  }

  private static Optional<String> read(String value, Consumer<Reader> reader) {
    if (!Gs1ValueLinters.isDigits(value)) {
      return problem("クーポンのデータは数字だけで書いてください");
    }
    try {
      reader.accept(new Reader(value));
      return ok();
    } catch (CouponProblem error) {
      return problem("クーポンの" + error.getMessage());
    }
  }

  private static void readCouponCode(Reader reader) {
    reader.lengthAndValue("事業者コード", 0, 6, PREFIX_BASE_LENGTH);
    reader.fixed("オファーコード", OFFER_CODE_LENGTH);
    reader.lengthAndValue("割引額", 1, 5, 0);
    readPurchase(reader, "1つ目");
    if (reader.startsField(1)) {
      reader.code("追加の購入条件のコード", code -> code <= 3);
      readPurchase(reader, "2つ目");
      reader.otherPrefix("2つ目");
    }
    if (reader.startsField(2)) {
      readPurchase(reader, "3つ目");
      reader.otherPrefix("3つ目");
    }
    int expiry = reader.startsField(3) ? reader.date("有効期限") : -1;
    if (reader.startsField(4)) {
      int start = reader.date("開始日");
      if (expiry != -1 && expiry < start) {
        throw new CouponProblem("有効期限が開始日より前です");
      }
    }
    if (reader.startsField(5)) {
      reader.lengthAndValue("シリアル番号", 0, 9, PREFIX_BASE_LENGTH);
    }
    if (reader.startsField(6)) {
      reader.lengthAndValue("小売業者の事業者コード", 1, 7, PREFIX_BASE_LENGTH);
    }
    if (reader.startsField(9)) {
      reader.code("割引のコード", code -> code <= 6 && code != 3 && code != 4);
      reader.code("割引の対象のコード", code -> code <= 2);
      reader.code("店舗クーポンの印", code -> true);
      reader.code("倍にしない印", code -> code <= 1);
    }
    if (!reader.isEmpty()) {
      throw new CouponProblem("項目は 1・2・3・4・5・6・9 を、この順に1つずつ書いてください");
    }
  }

  /** 購入条件（桁数の指示と値・条件のコード・商品群のコード）。 */
  private static void readPurchase(Reader reader, String which) {
    reader.lengthAndValue(which + "の購入条件", 1, 5, 0);
    reader.code(which + "の購入条件のコード", code -> code <= 4 || code == 9);
    reader.fixed(which + "の商品群のコード", FAMILY_CODE_LENGTH);
  }

  private static void readPositiveOffer(Reader reader) {
    reader.code("形式のコード", code -> code <= 1);
    reader.lengthAndValue("出資者の ID", 0, 6, PREFIX_BASE_LENGTH);
    reader.fixed("オファーコード", OFFER_CODE_LENGTH);
    reader.lengthAndValue("シリアル番号", 0, 9, PREFIX_BASE_LENGTH);
    if (!reader.isEmpty()) {
      throw new CouponProblem("データが長すぎます");
    }
  }

  /** クーポンのデータを先頭から読み進める。読めないところで CouponProblem を投げる。 */
  private static final class Reader {

    private String rest;

    Reader(String value) {
      this.rest = value;
    }

    boolean isEmpty() {
      return rest.isEmpty();
    }

    /** 次が、番号 field の省略できる項目か。そうなら番号を読み飛ばす。 */
    boolean startsField(int field) {
      if (rest.isEmpty() || digit() != field) {
        return false;
      }
      skip(1);
      return true;
    }

    /** 1桁の値。 */
    void code(String name, IntPredicate isValid) {
      require(1, name + "がありません");
      if (!isValid.test(digit())) {
        throw new CouponProblem(name + "が範囲外です");
      }
      skip(1);
    }

    void fixed(String name, int length) {
      require(length, name + "が途中で切れています");
      skip(length);
    }

    /** 桁数の指示（min〜max の1桁）と、指示 + base 桁の値。 */
    void lengthAndValue(String name, int min, int max, int base) {
      require(1, name + "の桁数の指示がありません");
      int indicator = digit();
      if (indicator < min || indicator > max) {
        throw new CouponProblem(name + "の桁数の指示は " + min + "〜" + max + " です");
      }
      require(1 + indicator + base, name + "が途中で切れています");
      skip(1 + indicator + base);
    }

    /** 2つ目・3つ目の事業者コード。桁数の指示は 0〜6 か 9（書かない）。 */
    void otherPrefix(String which) {
      require(1, which + "の事業者コードの桁数の指示がありません");
      int indicator = digit();
      if (indicator > 6 && indicator != SAME_PREFIX) {
        throw new CouponProblem(which + "の事業者コードの桁数の指示は 0〜6 か 9 です");
      }
      int length = 1 + (indicator == SAME_PREFIX ? 0 : indicator + PREFIX_BASE_LENGTH);
      require(length, which + "の事業者コードが途中で切れています");
      skip(length);
    }

    /** YYMMDD の日付。比べられるように YYMMDD のまま数にして返す。 */
    int date(String name) {
      require(DATE_LENGTH, name + "が途中で切れています");
      String date = rest.substring(0, DATE_LENGTH);
      int month = Gs1DateLinters.number(date, 2, 4);
      int days = Gs1DateLinters.daysInMonth(Gs1DateLinters.fullYear(Gs1DateLinters.number(date, 0, 2)), month);
      if (days < 0) {
        throw new CouponProblem(name + "の月が 01〜12 ではありません");
      }
      int day = Gs1DateLinters.number(date, 4, 6);
      if (day < 1 || day > days) {
        throw new CouponProblem(name + "の日が正しくありません");
      }
      skip(DATE_LENGTH);
      return Integer.parseInt(date);
    }

    private int digit() {
      return rest.charAt(0) - '0';
    }

    private void require(int length, String message) {
      if (rest.length() < length) {
        throw new CouponProblem(message);
      }
    }

    private void skip(int length) {
      rest = rest.substring(length);
    }
  }

  /** クーポンのデータを読めないこと。読み進める途中から抜けるために使い、外には出さない。 */
  private static final class CouponProblem extends RuntimeException {

    private static final long serialVersionUID = 1L;

    CouponProblem(String message) {
      super(message, null, false, false);
    }
  }
}
