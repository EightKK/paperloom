package dev.paperloom.pdf.barcode;

import java.util.ArrayList;
import java.util.List;

/**
 * Code 128 と GS1-128。コードセット A・B・C の選び方は {@link Code128Sets}（画面の bwip-js と同じ手順）。
 */
final class Code128 {

  /** 値 0〜106 のバーとスペースの幅（106 はストップ）。 */
  private static final String[] PATTERNS = {
    "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
    "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
    "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
    "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
    "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
    "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
    "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
    "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
    "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
    "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
    "114131", "311141", "411131", "211412", "211214", "211232", "2331112"
  };

  private static final int STOP = 106;
  /** 入力の中で FNC1 を表す値（文字ではない）。 */
  private static final int FNC1_MARK = Code128Sets.FNC1_MARK;

  private Code128() {}

  static Barcode encode(String value) {
    List<Integer> items = new ArrayList<>();
    // 1文字ずつ（コードポイントで）読む。char で読むと、𠮷 のような文字の片割れだけを知らせてしまう。
    for (int character : value.codePoints().toArray()) {
      if (character > 127) {
        throw new BarcodeException("Code 128 に使えない文字です（" + Character.toString(character) + "）。ASCII の文字だけを使えます");
      }
      items.add(character);
    }
    return symbol(items);
  }

  /** GS1-128。先頭と、長さが決まっていない AI の区切りに FNC1 を入れる。 */
  static Barcode encodeGs1(String value) {
    List<Integer> items = new ArrayList<>();
    items.add(FNC1_MARK);
    List<Gs1.Element> elements = Gs1.parse(value);
    for (int index = 0; index < elements.size(); index++) {
      Gs1.Element element = elements.get(index);
      for (char character : (element.ai() + element.data()).toCharArray()) {
        items.add((int) character);
      }
      if (!element.fixedLength() && index < elements.size() - 1) {
        items.add(FNC1_MARK);
      }
    }
    return symbol(items);
  }

  private static Barcode symbol(List<Integer> items) {
    List<Integer> codes = Code128Sets.encode(items);
    int checksum = codes.get(0);
    for (int index = 1; index < codes.size(); index++) {
      checksum += codes.get(index) * index;
    }
    codes.add(checksum % 103);
    codes.add(STOP);
    BarBuilder builder = new BarBuilder();
    codes.forEach(code -> builder.widths(PATTERNS[code]));
    return builder.build();
  }
}
