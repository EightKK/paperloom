package dev.paperloom.pdf.barcode;

import static dev.paperloom.pdf.barcode.Gs1Linter.ok;
import static dev.paperloom.pdf.barcode.Gs1Linter.problem;

import java.math.BigInteger;
import java.util.List;
import java.util.Optional;

/**
 * 表（コードの一覧や文字の集合）を使わない GS1 の検査。BWIPP の gs1process の同じ名前の lint〜 を書き写したもの。
 * 数字だけの部分（cset N）に使う検査は、文字の集合の検査を先に通っている。
 */
final class Gs1ValueLinters {

  /** 輸入者を表す1文字（lintimporteridx）。 */
  private static final String IMPORTER_INDEX = "-0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ_abcdefghijklmnopqrstuvwxyz";
  private static final String HEX_DIGITS = "0123456789ABCDEFabcdef";
  private static final String MAX_LATITUDE = "1800000000";
  private static final String MAX_LONGITUDE = "3600000000";
  private static final int COORDINATE_LENGTH = 10;

  private Gs1ValueLinters() {}

  /** lintcsum：最後の桁がモジュラス10のチェックディジット。 */
  static Optional<String> checksum(String value) {
    int sum = 0;
    for (int index = 0; index < value.length(); index++) {
      int digit = value.charAt(value.length() - 1 - index) - '0';
      sum += index % 2 == 0 ? digit : digit * 3;
    }
    return sum % 10 == 0 ? ok() : problem("チェックディジットが合いません");
  }

  /** lintgcppos1：先頭の2文字が数字（GS1 事業者コードの始まり）。 */
  static Optional<String> companyPrefixAtStart(String value) {
    if (value.length() < 2) {
      return problem("GS1 事業者コードを含めるには短すぎます");
    }
    return isDigit(value.charAt(0)) && isDigit(value.charAt(1))
        ? ok()
        : problem("先頭の2文字が数字ではありません（GS1 事業者コードで始めてください）");
  }

  /** lintgcppos2：2文字目から GS1 事業者コード（先頭の1桁は指示子など）。 */
  static Optional<String> companyPrefixAfterFirst(String value) {
    return companyPrefixAtStart(value.substring(1));
  }

  /** lintimporteridx */
  static Optional<String> importerIndex(String value) {
    return IMPORTER_INDEX.contains(value) ? ok() : problem("輸入者の文字は英数字・-・_ の1文字です");
  }

  /** lintzero */
  static Optional<String> zero(String value) {
    return value.equals("0") ? ok() : problem("0 でなければなりません");
  }

  /** lintnonzero */
  static Optional<String> nonZero(String value) {
    return value.chars().anyMatch(character -> character != '0') ? ok() : problem("0 は使えません");
  }

  /** lintnozeroprefix */
  static Optional<String> noZeroPrefix(String value) {
    return value.length() > 1 && value.charAt(0) == '0' ? problem("先頭に 0 は付けられません") : ok();
  }

  /** linthasnondigit */
  static Optional<String> hasNonDigit(String value) {
    return value.chars().allMatch(Gs1ValueLinters::isDigit) ? problem("数字以外の文字が1つは要ります") : ok();
  }

  /** linthyphen */
  static Optional<String> hyphen(String value) {
    return value.equals("-") ? ok() : problem("ハイフン（-）でなければなりません");
  }

  /** lintyesno */
  static Optional<String> yesNo(String value) {
    return oneOf(value, List.of("0", "1"), "0（いいえ）か 1（はい）にしてください");
  }

  /** lintwinding：巻き方向。 */
  static Optional<String> winding(String value) {
    return oneOf(value, List.of("0", "1", "9"), "巻き方向は 0・1・9 のどれかにしてください");
  }

  /** lintiso5218：性別のコード。 */
  static Optional<String> biologicalSex(String value) {
    return oneOf(value, List.of("0", "1", "2", "9"), "性別のコードは 0・1・2・9 のどれかにしてください");
  }

  /** lintpieceoftotal：前半が番号、後半が総数。 */
  static Optional<String> pieceOfTotal(String value) {
    if (value.length() % 2 != 0) {
      return problem("番号と総数の桁数が合いません");
    }
    BigInteger piece = new BigInteger(value.substring(0, value.length() / 2));
    BigInteger total = new BigInteger(value.substring(value.length() / 2));
    if (piece.signum() == 0) {
      return problem("番号が 0 です");
    }
    if (total.signum() == 0) {
      return problem("総数が 0 です");
    }
    return piece.compareTo(total) > 0 ? problem("番号が総数より大きくなっています") : ok();
  }

  /** lintposinseqslash：「位置/終わり」。 */
  static Optional<String> positionInSequence(String value) {
    int slash = value.indexOf('/');
    if (slash <= 0 || slash == value.length() - 1) {
      return problem("「位置/終わり」の形で書いてください");
    }
    String position = value.substring(0, slash);
    String end = value.substring(slash + 1);
    if (!isDigits(position) || !isDigits(end)) {
      return problem("位置と終わりは数字で書いてください");
    }
    if (position.charAt(0) == '0' || end.charAt(0) == '0') {
      return problem("位置と終わりの先頭に 0 は付けられません");
    }
    return new BigInteger(position).compareTo(new BigInteger(end)) > 0 ? problem("位置が終わりより大きくなっています") : ok();
  }

  /** lintpcenc：% の後は16進数の2文字（URL のパーセントエンコード）。 */
  static Optional<String> percentEncoding(String value) {
    for (int index = value.indexOf('%'); index >= 0; index = value.indexOf('%', index + 1)) {
      if (index + 2 >= value.length()) {
        return problem("% の後に16進数の2文字がありません");
      }
      if (HEX_DIGITS.indexOf(value.charAt(index + 1)) < 0 || HEX_DIGITS.indexOf(value.charAt(index + 2)) < 0) {
        return problem("% の後が16進数の2文字ではありません");
      }
    }
    return ok();
  }

  /** lintlatitude：10桁で、1800000000 まで。 */
  static Optional<String> latitude(String value) {
    return coordinate(value, MAX_LATITUDE, "緯度");
  }

  /** lintlongitude：10桁で、3600000000 まで。 */
  static Optional<String> longitude(String value) {
    return coordinate(value, MAX_LONGITUDE, "経度");
  }

  static boolean isDigits(String value) {
    return !value.isEmpty() && value.chars().allMatch(Gs1ValueLinters::isDigit);
  }

  private static boolean isDigit(int character) {
    return character >= '0' && character <= '9';
  }

  private static Optional<String> oneOf(String value, List<String> allowed, String message) {
    return allowed.contains(value) ? ok() : problem(message);
  }

  /** 桁数が同じ数字どうしなので、BWIPP と同じく文字列のまま大小を比べる。 */
  private static Optional<String> coordinate(String value, String max, String name) {
    if (value.length() != COORDINATE_LENGTH) {
      return problem(name + "は10桁で書いてください");
    }
    return value.compareTo(max) > 0 ? problem(name + "が " + max + " を超えています") : ok();
  }
}
