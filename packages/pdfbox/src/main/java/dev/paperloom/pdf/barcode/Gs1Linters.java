package dev.paperloom.pdf.barcode;

import static dev.paperloom.pdf.barcode.Gs1Linter.ok;
import static dev.paperloom.pdf.barcode.Gs1Linter.problem;

import dev.paperloom.pdf.json.JsonObject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI の規則の表（gs1-syntax.json）に書かれた検査の名前を、Java の検査にする。文字の集合とコードの一覧
 * （国・通貨・荷姿など）も表から読む。BWIPP が検査を足して表に知らない名前が出たときは、黙って通さずに例外にする。
 */
final class Gs1Linters {

  /** lintcsumalpha の重み。右端の文字から順に掛ける素数。 */
  private static final int[] PRIMES = {2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37, 41, 43, 47, 53, 59, 61, 67, 71, 73, 79, 83};
  private static final int ALPHA_CHECK_MODULUS = 1021;
  private static final int IBAN_MODULUS = 97;
  private static final String IBAN_CHARACTERS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  private static final int IBAN_MIN_LENGTH = 5;

  private final JsonObject characterSets;
  private final JsonObject codeLists;
  /** 読んだコードの一覧。同じ一覧を多くの AI が使うので、一覧ごとに一度だけ作る。 */
  private final Map<String, Set<String>> codeSets = new HashMap<>();

  /**
   * @param characterSets 文字の集合（cset82 など）。位置の順に並べた文字列
   * @param codeLists コードの一覧（iso3166 など）
   */
  Gs1Linters(JsonObject characterSets, JsonObject codeLists) {
    this.characterSets = characterSets;
    this.codeLists = codeLists;
  }

  /** 部分の文字の集合の検査。N は数字、X・Y・Z は BWIPP の cset82・cset39・cset64。 */
  Gs1Linter characterSet(String cset) {
    return switch (cset) {
      case "N" -> value -> Gs1ValueLinters.isDigits(value) ? ok() : problem("数字以外の文字があります");
      case "X" -> within(characterSets.string("cset82"), "GS1 の AI に使える82文字");
      case "Y" -> within(characterSets.string("cset39"), "数字・英大文字・# - /");
      case "Z" -> base64Url(characterSets.string("cset64"));
      default -> throw new IllegalStateException("gs1-syntax.json の文字の集合「" + cset + "」は Java で扱えません");
    };
  }

  /** 表に書かれた検査（lint〜）。 */
  Gs1Linter byName(String name) {
    return switch (name) {
      case "lintcsum" -> Gs1ValueLinters::checksum;
      case "lintcsumalpha" -> alphanumericCheck(characterSets.string("cset82"), characterSets.string("cset32"));
      case "lintgcppos1" -> Gs1ValueLinters::companyPrefixAtStart;
      case "lintgcppos2" -> Gs1ValueLinters::companyPrefixAfterFirst;
      case "lintimporteridx" -> Gs1ValueLinters::importerIndex;
      case "lintzero" -> Gs1ValueLinters::zero;
      case "lintnonzero" -> Gs1ValueLinters::nonZero;
      case "lintnozeroprefix" -> Gs1ValueLinters::noZeroPrefix;
      case "linthasnondigit" -> Gs1ValueLinters::hasNonDigit;
      case "linthyphen" -> Gs1ValueLinters::hyphen;
      case "lintyesno" -> Gs1ValueLinters::yesNo;
      case "lintwinding" -> Gs1ValueLinters::winding;
      case "lintiso5218" -> Gs1ValueLinters::biologicalSex;
      case "lintpieceoftotal" -> Gs1ValueLinters::pieceOfTotal;
      case "lintposinseqslash" -> Gs1ValueLinters::positionInSequence;
      case "lintpcenc" -> Gs1ValueLinters::percentEncoding;
      case "lintlatitude" -> Gs1ValueLinters::latitude;
      case "lintlongitude" -> Gs1ValueLinters::longitude;
      case "lintyymmd0" -> Gs1DateLinters::yymmd0;
      case "lintyymmdd" -> Gs1DateLinters::yymmdd;
      case "lintyyyymmdd" -> Gs1DateLinters::yyyymmdd;
      case "linthh" -> Gs1DateLinters::hh;
      case "lintmi" -> Gs1DateLinters::mi;
      case "lintss" -> Gs1DateLinters::ss;
      case "linthhmi" -> Gs1DateLinters::hhmi;
      case "lintcouponcode" -> Gs1CouponLinters::couponCode;
      case "lintcouponposoffer" -> Gs1CouponLinters::positiveOffer;
      case "lintiso3166" -> inList("iso3166", "国コード（ISO 3166 の数字）がありません");
      case "lintiso3166999" -> countryOr999();
      case "lintiso3166alpha2" -> inList("iso3166alpha2", "国コード（ISO 3166 の英字2文字）がありません");
      case "lintiso4217" -> inList("iso4217", "通貨コード（ISO 4217 の数字）がありません");
      case "lintmediatype" -> inList("aidcmediatype", "媒体の種類のコードがありません");
      case "lintpackagetype" -> inList("packagetype", "荷姿のコードがありません");
      case "lintiban" -> iban();
      default -> throw new IllegalStateException("gs1-syntax.json の検査「" + name + "」は Java で実装していません");
    };
  }

  private static Gs1Linter within(String allowed, String description) {
    return value -> {
      for (char character : value.toCharArray()) {
        if (allowed.indexOf(character) < 0) {
          return problem("使えない文字「" + character + "」があります（使えるのは" + description + "）");
        }
      }
      return ok();
    };
  }

  /**
   * cset64（URL で使う Base64）。最初の = から後は埋め草。BWIPP は = の前の文字数を 3 で割った余りで埋め草の数を
   * 確かめる（余り 1 なら ==、余り 2 なら =）ので、ブラウザとそろえるためにそのまま書き写す。
   */
  private static Gs1Linter base64Url(String allowed) {
    Gs1Linter characters = within(allowed, "英数字・-・_");
    return value -> {
      int padding = value.indexOf('=');
      if (padding < 0) {
        return characters.check(value);
      }
      String body = value.substring(0, padding);
      String rest = value.substring(padding + 1);
      int remainder = body.length() % 3;
      boolean isValidPadding = remainder == 1 && rest.equals("=") || remainder == 2 && rest.isEmpty();
      return isValidPadding ? characters.check(body) : problem("埋め草（=）の数が合いません");
    };
  }

  private Gs1Linter inList(String listName, String message) {
    Set<String> codes = codes(listName);
    return value -> codes.contains(value) ? ok() : problem(message + "（" + value + "）");
  }

  private Gs1Linter countryOr999() {
    Gs1Linter country = inList("iso3166", "国コード（ISO 3166 の数字）がなく、999 でもありません");
    return value -> value.equals("999") ? ok() : country.check(value);
  }

  /** lintiban：英大文字と数字で5文字以上、検査数字（モジュラス97）が合い、先頭2文字が国コード。 */
  private Gs1Linter iban() {
    Gs1Linter country = inList("iso3166alpha2", "IBAN の国コードがありません");
    return value -> {
      if (value.length() < IBAN_MIN_LENGTH) {
        return problem("IBAN が短すぎます");
      }
      if (value.chars().anyMatch(character -> IBAN_CHARACTERS.indexOf(character) < 0)) {
        return problem("IBAN に使えるのは英大文字と数字だけです");
      }
      // 先頭の4文字を最後に回し、英字を 10〜35 の2桁にして、97 で割った余りが 1 になること。
      int remainder = 0;
      for (char character : (value.substring(4) + value.substring(0, 4)).toCharArray()) {
        int number = IBAN_CHARACTERS.indexOf(character);
        remainder = number < 10 ? (remainder * 10 + number) % IBAN_MODULUS : (remainder * 100 + number) % IBAN_MODULUS;
      }
      return remainder == 1 ? country.check(value.substring(0, 2)) : problem("IBAN の検査数字が合いません");
    };
  }

  /**
   * lintcsumalpha：最後の2文字が検査文字（cset32）。それより前の文字の cset82 での位置に、右から素数を掛けて足し、
   * 1021 で割った余りが検査文字の表す数（1文字目 × 32 + 2文字目）になること。
   */
  private static Gs1Linter alphanumericCheck(String cset82, String cset32) {
    return value -> {
      if (value.length() < 2) {
        return problem("検査文字を含めるには短すぎます");
      }
      String body = value.substring(0, value.length() - 2);
      int first = cset32.indexOf(value.charAt(value.length() - 2));
      int second = cset32.indexOf(value.charAt(value.length() - 1));
      if (body.chars().anyMatch(character -> cset82.indexOf(character) < 0) || first < 0 || second < 0) {
        return problem("検査文字に使えない文字があります");
      }
      if (body.length() > PRIMES.length) {
        return problem("検査文字で確かめるには長すぎます");
      }
      int sum = 0;
      for (int index = 0; index < body.length(); index++) {
        sum += cset82.indexOf(body.charAt(index)) * PRIMES[body.length() - 1 - index];
      }
      return sum % ALPHA_CHECK_MODULUS == first * 32 + second ? ok() : problem("検査文字が合いません");
    };
  }

  private Set<String> codes(String listName) {
    return codeSets.computeIfAbsent(listName, name -> {
      List<Object> items = codeLists.list(name);
      if (items.isEmpty()) {
        throw new IllegalStateException("gs1-syntax.json にコードの一覧「" + name + "」がありません");
      }
      return Set.copyOf(items.stream().map(item -> (String) item).toList());
    });
  }
}
