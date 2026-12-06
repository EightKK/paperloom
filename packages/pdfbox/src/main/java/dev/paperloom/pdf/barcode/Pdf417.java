package dev.paperloom.pdf.barcode;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PDF417。bwip-js（BWIPP）と同じ手順で、同じ図柄にする。
 *
 * <ol>
 *   <li>値を UTF-8 のバイトにし、数字が13個以上続くところは数値、テキストの文字が5個以上続くところは
 *       テキスト、それ以外はバイトの圧縮にする
 *   <li>テキストは4つの小モード（英大文字・英小文字・数字と記号・記号）の切り替えが最も少なくなるように並べる
 *   <li>誤り訂正のレベルはデータの量で決め、列の数は縦横の比が 1:3 に近くなるように決める
 * </ol>
 */
final class Pdf417 {

  // ページの中の状態（圧縮の種類）。
  private static final int TEXT = 0;
  private static final int NUMERIC = 1;
  private static final int BYTE = 2;
  // テキストの小モード。
  private static final int ALPHA = 0;
  private static final int LOWER = 1;
  private static final int MIXED = 2;
  private static final int PUNCT = 3;
  // 圧縮の切り替え（列の中の印）。
  private static final int LATCH_TEXT = -1;
  private static final int LATCH_NUMERIC = -2;
  private static final int LATCH_BYTE = -3;
  private static final int LATCH_BYTE6 = -4;
  private static final int SHIFT_BYTE = -5;
  // 小モードの切り替え。
  private static final int AL = -6;
  private static final int LL = -7;
  private static final int ML = -8;
  private static final int PL = -9;
  private static final int AS = -10;
  private static final int PS = -11;
  /** 届かない状態のコスト。 */
  private static final int EMPTY = 40000;
  private static final int PRIME = 929;

  /** 小モードごとの、値（0〜29）に対応する文字。数値は文字コードか切り替えの印。 */
  private static final int[][] CHARMAPS = {
    {'A', 'a', '0', ';'}, {'B', 'b', '1', '<'}, {'C', 'c', '2', '>'}, {'D', 'd', '3', '@'},
    {'E', 'e', '4', '['}, {'F', 'f', '5', '\\'}, {'G', 'g', '6', ']'}, {'H', 'h', '7', '_'},
    {'I', 'i', '8', '`'}, {'J', 'j', '9', '~'}, {'K', 'k', '&', '!'}, {'L', 'l', 13, 13},
    {'M', 'm', 9, 9}, {'N', 'n', ',', ','}, {'O', 'o', ':', ':'}, {'P', 'p', '#', 10},
    {'Q', 'q', '-', '-'}, {'R', 'r', '.', '.'}, {'S', 's', '$', '$'}, {'T', 't', '/', '/'},
    {'U', 'u', '+', '"'}, {'V', 'v', '%', '|'}, {'W', 'w', '*', '*'}, {'X', 'x', '=', '('},
    {'Y', 'y', '^', ')'}, {'Z', 'z', PL, '?'}, {' ', ' ', ' ', '{'}, {LL, AS, LL, '}'},
    {ML, ML, AL, '\''}, {PS, PS, PS, AL},
  };
  /** 小モード x から y へ切り替える長さ。 */
  private static final int[][] LATCH_LENGTH = {{0, 1, 1, 2}, {2, 0, 1, 2}, {1, 1, 0, 1}, {1, 2, 2, 0}};
  /** 小モード x から y へ切り替える印の並び。 */
  private static final int[][][] LATCH_SEQUENCE = {
    {{}, {LL}, {ML}, {ML, PL}},
    {{ML, AL}, {}, {ML}, {ML, PL}},
    {{AL}, {LL}, {}, {PL}},
    {{AL}, {AL, LL}, {AL, ML}, {}},
  };
  /** 小モード x から y の1文字だけを使う（シフト）長さ。 */
  private static final int[][] SHIFT_LENGTH = {
    {EMPTY, EMPTY, EMPTY, 1}, {1, EMPTY, EMPTY, 1}, {EMPTY, EMPTY, EMPTY, 1}, {EMPTY, EMPTY, EMPTY, EMPTY},
  };
  /** 小モードごとの、文字（と印）から値への対応。 */
  private static final List<Map<Integer, Integer>> CHAR_VALUES = charValues();
  private static final int[] ALOG = new int[PRIME];
  private static final int[] LOG = new int[PRIME];
  private static final String START = "11111111010101000";
  private static final String STOP = "111111101000101001";

  static {
    ALOG[0] = 1;
    for (int index = 1; index < PRIME; index++) {
      ALOG[index] = ALOG[index - 1] * 3 % PRIME;
    }
    for (int index = 0; index < PRIME - 1; index++) {
      LOG[ALOG[index]] = index;
    }
  }

  private Pdf417() {}

  static Barcode encode(String value) {
    int[] message = unsigned(BarcodeText.utf8(value));
    if (message.length > 2713) {
      throw new BarcodeException("PDF417 に入りきらない長さの値です");
    }
    int[] data = encodeData(message);
    if (data.length > 926) {
      throw new BarcodeException("PDF417 に入りきらない長さの値です");
    }
    return symbol(data);
  }

  // ---- データのコード語 ----

  private static int[] encodeData(int[] message) {
    List<Object> sequence = segments(message);
    List<Integer> codewords = new ArrayList<>();
    int state = TEXT;
    int[] submode = {ALPHA};
    for (int index = 0; index < sequence.size(); index++) {
      Object item = sequence.get(index);
      if (item instanceof int[] characters) {
        switch (state) {
          case TEXT -> addAll(codewords, encodeText(characters, submode));
          case NUMERIC -> addAll(codewords, encodeNumeric(characters));
          default -> addAll(codewords, encodeBytes(characters));
        }
        continue;
      }
      int latch = (Integer) item;
      codewords.add(latchCodeword(latch));
      switch (latch) {
        case LATCH_TEXT -> {
          state = TEXT;
          submode[0] = ALPHA;
        }
        case LATCH_NUMERIC -> state = NUMERIC;
        case LATCH_BYTE, LATCH_BYTE6 -> state = BYTE;
        default -> {
          index++;
          addAll(codewords, encodeBytes((int[]) sequence.get(index)));
        }
      }
    }
    return codewords.stream().mapToInt(Integer::intValue).toArray();
  }

  /** 圧縮の種類ごとに分けた並び。切り替えの印（Integer）と文字の並び（int[]）が交互に入る。 */
  private static List<Object> segments(int[] message) {
    int length = message.length;
    int[] digits = new int[length + 1];
    int[] texts = new int[length + 1];
    int[] bytes = new int[length + 1];
    for (int index = length - 1; index >= 0; index--) {
      int character = message[index];
      if (character >= '0' && character <= '9') {
        digits[index] = digits[index + 1] + 1;
      }
      if (isText(character) && digits[index] < 13) {
        texts[index] = texts[index + 1] + 1;
      }
      if (texts[index] < 5 && digits[index] < 13) {
        bytes[index] = bytes[index + 1] + 1;
      }
    }
    List<Object> sequence = new ArrayList<>();
    int state = TEXT;
    int position = 0;
    while (position < length) {
      int numeric = digits[position];
      if (numeric >= 13 || (numeric == length && numeric >= 8)) {
        sequence.add(LATCH_NUMERIC);
        sequence.add(Arrays.copyOfRange(message, position, position + numeric));
        state = NUMERIC;
        position += numeric;
        continue;
      }
      int text = texts[position];
      if (text >= 5) {
        if (state != TEXT) {
          sequence.add(LATCH_TEXT);
        }
        sequence.add(Arrays.copyOfRange(message, position, position + text));
        state = TEXT;
        position += text;
        continue;
      }
      int run = bytes[position];
      if (run == 1 && state == TEXT) {
        sequence.add(SHIFT_BYTE);
        sequence.add(Arrays.copyOfRange(message, position, position + 1));
        position += 1;
        continue;
      }
      sequence.add(run % 6 != 0 ? LATCH_BYTE : LATCH_BYTE6);
      sequence.add(Arrays.copyOfRange(message, position, position + run));
      state = BYTE;
      position += run;
    }
    return sequence;
  }

  private static int latchCodeword(int latch) {
    return switch (latch) {
      case LATCH_TEXT -> 900;
      case LATCH_BYTE -> 901;
      case LATCH_BYTE6 -> 924;
      case LATCH_NUMERIC -> 902;
      default -> 913;
    };
  }

  /**
   * テキストの圧縮。小モードの切り替えとシフトの長さが最も短くなる並びを、文字ごとに4つの小モードで
   * 求めていく。submode は前のテキストから続く小モードで、終わりの小モードに書き換える。
   */
  private static int[] encodeText(int[] input, int[] submode) {
    List<List<Integer>> current = newSequences();
    int[] currentCost = {EMPTY, EMPTY, EMPTY, EMPTY};
    currentCost[submode[0]] = 0;
    for (int character : input) {
      relaxLatches(current, currentCost);
      List<List<Integer>> next = newSequences();
      int[] nextCost = {EMPTY, EMPTY, EMPTY, EMPTY};
      for (int x = 0; x < 4; x++) {
        if (!CHAR_VALUES.get(x).containsKey(character)) {
          continue;
        }
        int cost = currentCost[x] + 1;
        if (cost < nextCost[x]) {
          nextCost[x] = cost;
          List<Integer> extended = new ArrayList<>(current.get(x));
          extended.add(character);
          next.set(x, extended);
        }
        for (int y = 0; y < 4; y++) {
          if (x == y) {
            continue;
          }
          int shifted = currentCost[y] + SHIFT_LENGTH[y][x] + 1;
          if (shifted < nextCost[y]) {
            nextCost[y] = shifted;
            List<Integer> shift = new ArrayList<>(current.get(y));
            shift.add(x == ALPHA ? AS : PS);
            shift.add(character);
            next.set(y, shift);
          }
        }
      }
      current = next;
      currentCost = nextCost;
    }
    int best = -1;
    int bestCost = EMPTY;
    for (int mode = 0; mode < 4; mode++) {
      if (currentCost[mode] < bestCost) {
        bestCost = currentCost[mode];
        best = mode;
      }
    }
    List<Integer> values = new ArrayList<>();
    List<Integer> chosen = best < 0 ? List.of() : current.get(best);
    for (int index = 0; index < chosen.size(); index++) {
      int item = chosen.get(index);
      values.add(CHAR_VALUES.get(submode[0]).get(item));
      if (item == AS || item == PS) {
        index++;
        values.add(CHAR_VALUES.get(item == AS ? ALPHA : PUNCT).get(chosen.get(index)));
      }
      switch (item) {
        case AL -> submode[0] = ALPHA;
        case LL -> submode[0] = LOWER;
        case ML -> submode[0] = MIXED;
        case PL -> submode[0] = PUNCT;
        default -> {
          // 文字かシフト。小モードは変わらない。
        }
      }
    }
    if (values.size() % 2 == 1) {
      // 奇数個なら埋める。記号の小モードでは英大文字へ戻し、それ以外は記号のシフトで埋める。
      if (submode[0] == PUNCT) {
        values.add(CHAR_VALUES.get(PUNCT).get(AL));
        submode[0] = ALPHA;
      } else {
        values.add(CHAR_VALUES.get(submode[0]).get(PS));
      }
    }
    int[] codewords = new int[values.size() / 2];
    for (int index = 0; index < codewords.length; index++) {
      codewords[index] = values.get(index * 2) * 30 + values.get(index * 2 + 1);
    }
    return codewords;
  }

  /** ほかの小モードから切り替えたほうが短くなる限り、並びを置き換える。 */
  private static void relaxLatches(List<List<Integer>> sequences, int[] costs) {
    boolean improved = true;
    while (improved) {
      improved = false;
      for (int x = 0; x < 4; x++) {
        for (int y = 0; y < 4; y++) {
          int cost = costs[x] + LATCH_LENGTH[x][y];
          if (cost < costs[y]) {
            costs[y] = cost;
            List<Integer> copy = new ArrayList<>(sequences.get(x));
            for (int latch : LATCH_SEQUENCE[x][y]) {
              copy.add(latch);
            }
            sequences.set(y, copy);
            improved = true;
          }
        }
      }
    }
  }

  /** 数値の圧縮。44桁ずつ、先頭に 1 を付けた数を 900 進数にする。 */
  private static int[] encodeNumeric(int[] input) {
    List<Integer> codewords = new ArrayList<>();
    for (int start = 0; start < input.length; start += 44) {
      StringBuilder digits = new StringBuilder("1");
      for (int index = start; index < Math.min(start + 44, input.length); index++) {
        digits.append((char) input[index]);
      }
      BigInteger number = new BigInteger(digits.toString());
      List<Integer> group = new ArrayList<>();
      BigInteger base = BigInteger.valueOf(900);
      while (number.signum() > 0) {
        BigInteger[] divided = number.divideAndRemainder(base);
        group.add(0, divided[1].intValue());
        number = divided[0];
      }
      codewords.addAll(group);
    }
    return codewords.stream().mapToInt(Integer::intValue).toArray();
  }

  /** バイトの圧縮。6バイトずつ 900 進数の5つのコード語にし、残りはそのまま。 */
  private static int[] encodeBytes(int[] input) {
    List<Integer> codewords = new ArrayList<>();
    int full = input.length / 6 * 6;
    for (int start = 0; start < full; start += 6) {
      long value = 0;
      for (int index = start; index < start + 6; index++) {
        value = value * 256 + input[index];
      }
      int[] group = new int[5];
      for (int index = 4; index >= 0; index--) {
        group[index] = (int) (value % 900);
        value /= 900;
      }
      for (int codeword : group) {
        codewords.add(codeword);
      }
    }
    for (int index = full; index < input.length; index++) {
      codewords.add(input[index]);
    }
    return codewords.stream().mapToInt(Integer::intValue).toArray();
  }

  // ---- 大きさ・誤り訂正・図柄 ----

  private static Barcode symbol(int[] data) {
    int count = data.length;
    int level = count <= 40 ? 2 : count <= 160 ? 3 : count <= 320 ? 4 : 5;
    int maxLevel = log2Floor(928 - 1 - count) - 1;
    level = Math.min(level, maxLevel);
    int eccCount = 1 << (level + 1);
    int columns = (int) Math.floor(Math.sqrt((count + eccCount) / 3.0) + 0.5);
    columns = Math.max(columns, 1);
    int rows = (int) Math.ceil((count + eccCount + 1) / (double) columns);
    rows = Math.max(rows, 3);
    if (rows > 90) {
      throw new BarcodeException("PDF417 に入りきらない長さの値です");
    }
    // 行と列の数が決まった後、空きに収まる限り誤り訂正のレベルを上げる。
    int raised = Math.min(log2Floor(columns * rows - 1 - count) - 1, 8);
    if (raised > level) {
      level = raised;
      eccCount = 1 << (level + 1);
    }
    int dataLength = columns * rows - eccCount;
    int[] codewords = new int[columns * rows];
    codewords[0] = dataLength;
    System.arraycopy(data, 0, codewords, 1, count);
    Arrays.fill(codewords, count + 1, dataLength, 900);
    int[] ecc = errorCorrection(codewords, dataLength, eccCount);
    System.arraycopy(ecc, 0, codewords, dataLength, eccCount);
    return new Barcode(Barcode.Kind.STACKED, rowsOf(codewords, columns, rows, level), new Barcode.FourState[0]);
  }

  private static boolean[][] rowsOf(int[] codewords, int columns, int rows, int level) {
    int width = 17 * columns + 69;
    boolean[][] modules = new boolean[rows][width];
    for (int row = 0; row < rows; row++) {
      int cluster = row % 3;
      int base = row / 3 * 30;
      int left;
      int right;
      if (cluster == 0) {
        left = base + (rows - 1) / 3;
        right = base + columns - 1;
      } else if (cluster == 1) {
        left = base + level * 3 + (rows - 1) % 3;
        right = base + (rows - 1) / 3;
      } else {
        left = base + columns - 1;
        right = base + level * 3 + (rows - 1) % 3;
      }
      StringBuilder bits = new StringBuilder(START).append(bitsOf(left, cluster));
      for (int column = 0; column < columns; column++) {
        bits.append(bitsOf(codewords[row * columns + column], cluster));
      }
      bits.append(bitsOf(right, cluster)).append(STOP);
      for (int index = 0; index < width; index++) {
        modules[row][index] = bits.charAt(index) == '1';
      }
    }
    return modules;
  }

  private static String bitsOf(int codeword, int cluster) {
    String bits = Integer.toBinaryString(Pdf417Clusters.CLUSTERS[cluster][codeword]);
    return "0".repeat(17 - bits.length()) + bits;
  }

  /** 誤り訂正のコード語（929 を法とするリード・ソロモン符号）。 */
  private static int[] errorCorrection(int[] codewords, int dataLength, int eccCount) {
    int[] coefficients = generator(eccCount);
    int[] register = new int[eccCount];
    for (int index = 0; index < dataLength; index++) {
      int feedback = Math.floorMod(codewords[index] - register[0], PRIME);
      for (int j = 0; j < eccCount - 1; j++) {
        register[j] = (register[j + 1] + coefficients[eccCount - 1 - j] * feedback) % PRIME;
      }
      register[eccCount - 1] = coefficients[0] * feedback % PRIME;
    }
    return register;
  }

  /** 生成多項式の係数。BWIPP と同じく、1つおきに符号を反転した値にする。 */
  private static int[] generator(int count) {
    int[] coefficients = new int[count + 1];
    coefficients[0] = 1;
    for (int i = 1; i <= count; i++) {
      coefficients[i] = coefficients[i - 1];
      int factor = ALOG[i];
      for (int j = i - 1; j >= 1; j--) {
        coefficients[j] = (multiply(coefficients[j], factor) + coefficients[j - 1]) % PRIME;
      }
      coefficients[0] = multiply(coefficients[0], factor);
    }
    int[] result = Arrays.copyOf(coefficients, count);
    for (int index = count - 1; index >= 0; index -= 2) {
      result[index] = PRIME - result[index];
    }
    return result;
  }

  private static int multiply(int a, int b) {
    if (a == 0 || b == 0) {
      return 0;
    }
    return ALOG[(LOG[a] + LOG[b]) % (PRIME - 1)];
  }

  // ---- 道具 ----

  private static boolean isText(int character) {
    for (Map<Integer, Integer> values : CHAR_VALUES) {
      if (values.containsKey(character)) {
        return true;
      }
    }
    return false;
  }

  private static List<Map<Integer, Integer>> charValues() {
    List<Map<Integer, Integer>> values = new ArrayList<>();
    for (int mode = 0; mode < 4; mode++) {
      Map<Integer, Integer> map = new HashMap<>();
      for (int value = 0; value < CHARMAPS.length; value++) {
        map.put(CHARMAPS[value][mode], value);
      }
      values.add(map);
    }
    return values;
  }

  private static List<List<Integer>> newSequences() {
    List<List<Integer>> sequences = new ArrayList<>();
    for (int mode = 0; mode < 4; mode++) {
      sequences.add(new ArrayList<>());
    }
    return sequences;
  }

  private static int log2Floor(int value) {
    return value <= 0 ? -1 : (int) (StrictMath.log(value) / StrictMath.log(2));
  }

  private static int[] unsigned(byte[] bytes) {
    int[] result = new int[bytes.length];
    for (int index = 0; index < bytes.length; index++) {
      result[index] = bytes[index] & 0xFF;
    }
    return result;
  }

  private static void addAll(List<Integer> target, int[] values) {
    for (int value : values) {
      target.add(value);
    }
  }
}
