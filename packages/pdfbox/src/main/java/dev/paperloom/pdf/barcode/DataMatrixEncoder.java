package dev.paperloom.pdf.barcode;

import java.util.ArrayList;
import java.util.List;

/**
 * DataMatrix のデータのコード語を作る。ASCII・C40・Text・X12・EDIFACT・Base256 の6つの符号化を、
 * 先の文字を見積もって切り替える（ISO/IEC 16022 の付属書 P の考え方）。切り替えの規則と終わりの扱いは
 * BWIPP（Barcode Writer in Pure PostScript）の datamatrix と同じにした。
 *
 * <p>値は 0〜255 のバイトの並び。FNC1（GS1 の区切り）は {@link #FNC1} で表す。
 */
final class DataMatrixEncoder {

  /** 値の並びの中の FNC1。 */
  static final int FNC1 = -1;

  private static final int A = 0;
  private static final int C = 1;
  private static final int T = 2;
  private static final int X = 3;
  private static final int E = 4;
  private static final int B = 5;

  private static final int LATCH_C40 = 230;
  private static final int LATCH_BASE256 = 231;
  private static final int FNC1_CODEWORD = 232;
  private static final int UPPER_SHIFT = 235;
  private static final int LATCH_X12 = 238;
  private static final int LATCH_TEXT = 239;
  private static final int LATCH_EDIFACT = 240;
  private static final int UNLATCH = 254;
  private static final int[] LATCHES = {-1, LATCH_C40, LATCH_TEXT, LATCH_X12, LATCH_EDIFACT, LATCH_BASE256};

  /** C40・Text の「シフト1〜3」の値。 */
  private static final int SHIFT1 = 0;
  private static final int SHIFT2 = 1;
  private static final int SHIFT3 = 2;
  private static final int EDIFACT_UNLATCH = 31;

  /** 正方形のシンボルのデータのコード語の数（小さい順）。 */
  static final int[] CAPACITIES = {
    3, 5, 8, 12, 18, 22, 30, 36, 44, 62, 86, 114, 144, 174, 204, 280, 368, 456, 576, 696, 816, 1050, 1304, 1558
  };

  private final int[] msg;
  private final int length;
  private final int[] numD;
  private final int[] nextXterm;
  private final int[] nextNonX;
  private final List<Integer> cws = new ArrayList<>();
  private int mode = A;
  private int i;

  private DataMatrixEncoder(int[] msg) {
    this.msg = msg;
    this.length = msg.length;
    numD = new int[length + 1];
    nextXterm = new int[length + 1];
    nextNonX = new int[length + 1];
    nextXterm[length] = 9999;
    nextNonX[length] = 9999;
    for (int k = length - 1; k >= 0; k--) {
      int c = msg[k];
      if (c >= '0' && c <= '9') {
        numD[k] = numD[k + 1] + 1;
      }
      nextXterm[k] = c == 13 || c == 42 || c == 62 ? 0 : Math.min(nextXterm[k + 1] + 1, 10000);
      nextNonX[k] = !isX(c) ? 0 : Math.min(nextNonX[k + 1] + 1, 10000);
    }
  }

  /** データのコード語（埋め草の前）。 */
  static List<Integer> encode(int[] msg) {
    DataMatrixEncoder encoder = new DataMatrixEncoder(msg);
    encoder.run();
    return encoder.cws;
  }

  /**
   * 今の位置 index から、収まる最も小さいシンボルを満たすまでに残るコード語の数。
   */
  static int remaining(int index) {
    if (index >= CAPACITIES[CAPACITIES.length - 1]) {
      throw new BarcodeException("DataMatrix に入りきらない長さの値です");
    }
    for (int capacity : CAPACITIES) {
      if (capacity >= index + 1) {
        return capacity - index;
      }
    }
    throw new BarcodeException("DataMatrix に入りきらない長さの値です");
  }

  private void run() {
    if (length > 0 && msg[0] == FNC1) {
      add(FNC1_CODEWORD);
      i = 1;
    }
    while (i < length) {
      switch (mode) {
        case A -> encodeAscii();
        case C, T, X -> encodeCtx();
        case E -> encodeEdifact();
        default -> encodeBase256();
      }
    }
  }

  private void add(int codeword) {
    if (cws.size() >= CAPACITIES[CAPACITIES.length - 1]) {
      throw new BarcodeException("DataMatrix に入りきらない長さの値です");
    }
    cws.add(codeword);
  }

  private void addAll(int[] codewords) {
    for (int codeword : codewords) {
      add(codeword);
    }
  }

  // ---- 文字の種類 ----

  private static boolean isDigit(int c) {
    return c >= '0' && c <= '9';
  }

  private static boolean isC(int c) {
    return c == ' ' || isDigit(c) || (c >= 'A' && c <= 'Z');
  }

  private static boolean isT(int c) {
    return c == ' ' || isDigit(c) || (c >= 'a' && c <= 'z');
  }

  private static boolean isX(int c) {
    return c == 13 || c == 42 || c == 62 || c == ' ' || isDigit(c) || (c >= 'A' && c <= 'Z');
  }

  private static boolean isE(int c) {
    return c >= 32 && c <= 94;
  }

  // ---- 各符号化の値 ----

  /** ASCII 符号化の1文字分のコード語。 */
  private static int[] asciiValues(int c) {
    if (c == FNC1) {
      return new int[] {FNC1_CODEWORD};
    }
    if (c > 127) {
      return new int[] {UPPER_SHIFT, c - 128 + 1};
    }
    return new int[] {c + 1};
  }

  /** C40 か Text の1文字分の値。表せないものはない（拡張 ASCII は上位シフトで表す）。 */
  private static int[] ctValues(int c, boolean text) {
    if (c == FNC1) {
      return new int[] {SHIFT2, 27};
    }
    if (c > 127) {
      int[] rest = ctValues(c - 128, text);
      int[] values = new int[rest.length + 2];
      values[0] = SHIFT2;
      values[1] = 30;
      System.arraycopy(rest, 0, values, 2, rest.length);
      return values;
    }
    if (c == ' ') {
      return new int[] {3};
    }
    if (isDigit(c)) {
      return new int[] {c - 44};
    }
    if (!text && c >= 'A' && c <= 'Z') {
      return new int[] {c - 51};
    }
    if (text && c >= 'a' && c <= 'z') {
      return new int[] {c - 83};
    }
    if (c <= 31) {
      return new int[] {SHIFT1, c};
    }
    if (c >= 33 && c <= 47) {
      return new int[] {SHIFT2, c - 33};
    }
    if (c >= 58 && c <= 64) {
      return new int[] {SHIFT2, c - 43};
    }
    if (c >= 91 && c <= 95) {
      return new int[] {SHIFT2, c - 69};
    }
    if (!text) {
      return new int[] {SHIFT3, c - 96};
    }
    if (c == 96) {
      return new int[] {SHIFT3, 0};
    }
    if (c >= 'A' && c <= 'Z') {
      return new int[] {SHIFT3, c - 64};
    }
    return new int[] {SHIFT3, c - 96};
  }

  /** X12 の1文字分の値。表せなければ null。 */
  private static int[] x12Values(int c) {
    if (!isX(c)) {
      return null;
    }
    return switch (c) {
      case 13 -> new int[] {0};
      case 42 -> new int[] {1};
      case 62 -> new int[] {2};
      case ' ' -> new int[] {3};
      default -> new int[] {isDigit(c) ? c - 44 : c - 51};
    };
  }

  /** 今の符号化（C40・Text・X12）での値。表せなければ null。 */
  private int[] ctxValues(int c) {
    return switch (mode) {
      case C -> ctValues(c, false);
      case T -> ctValues(c, true);
      default -> x12Values(c);
    };
  }

  // ---- 先読みで符号化を選ぶ ----

  private boolean xtermFirst(int index) {
    return nextXterm[index] < nextNonX[index];
  }

  private static boolean allLe(double value, double... others) {
    for (double other : others) {
      if (!(value <= other)) {
        return false;
      }
    }
    return true;
  }

  private static boolean allLt(double value, double... others) {
    for (double other : others) {
      if (!(value < other)) {
        return false;
      }
    }
    return true;
  }

  // 見積もりの値は BWIPP（PostScript の単精度の実数）と同じく、足すたびに単精度に丸める。
  // 3分の1の倍数も、単精度の10進表記の値（bwip-js と同じ）を使う。
  private static final double TWO_THIRDS = 0.6666667;
  private static final double FOUR_THIRDS = 1.3333334;
  private static final double EIGHT_THIRDS = 2.6666667;
  private static final double TEN_THIRDS = 3.3333334;
  private static final double THIRTEEN_THIRDS = 4.3333334;

  /** 整数でなければ単精度に丸める。 */
  private static double single(double value) {
    return value == (int) value ? value : (double) (float) value;
  }

  /** 位置 i から先を見積もり、次に使う符号化を選ぶ（BWIPP の lookup）。 */
  private int lookup() {
    double ac = 1.0;
    double cc = 2.0;
    double tc = 2.0;
    double xc = 2.0;
    double ec = 2.0;
    double bc = 2.25;
    if (mode == A) {
      ac = 0.0;
      cc = 1.0;
      tc = 1.0;
      xc = 1.0;
      ec = 1.0;
      bc = 1.25;
    }
    switch (mode) {
      case C -> cc = 0.0;
      case T -> tc = 0.0;
      case X -> xc = 0.0;
      case E -> ec = 0.0;
      case B -> bc = 0.0;
      default -> {}
    }
    boolean isFnc1 = msg[i] == FNC1;
    for (int k = 0; ; k++) {
      if (i + k == length) {
        ac = Math.ceil(ac);
        cc = Math.ceil(cc);
        tc = Math.ceil(tc);
        xc = Math.ceil(xc);
        ec = Math.ceil(ec);
        bc = Math.ceil(bc);
        if (allLe(ac, cc, tc, xc, ec, bc)) {
          return A;
        }
        if (allLt(bc, ac, cc, tc, xc, ec)) {
          return isFnc1 ? A : B;
        }
        if (allLt(ec, ac, cc, tc, xc, bc)) {
          return E;
        }
        if (allLt(tc, ac, cc, xc, ec, bc)) {
          return T;
        }
        if (allLt(xc, ac, cc, tc, ec, bc)) {
          return X;
        }
        return C;
      }
      int c = msg[i + k];
      boolean extended = c > 127;
      ac = isDigit(c) ? single(ac + 1.0 / 2) : extended ? Math.ceil(ac) + 2 : Math.ceil(ac) + 1;
      cc = single(cc + (isC(c) ? TWO_THIRDS : extended ? EIGHT_THIRDS : FOUR_THIRDS));
      tc = single(tc + (isT(c) ? TWO_THIRDS : extended ? EIGHT_THIRDS : FOUR_THIRDS));
      xc = single(xc + (isX(c) ? TWO_THIRDS : extended ? THIRTEEN_THIRDS : TEN_THIRDS));
      ec = single(ec + (isE(c) ? 3.0 / 4 : extended ? 17.0 / 4 : 13.0 / 4));
      bc = c < 0 ? bc + 4 : bc + 1;
      if (k >= 4) {
        if (allLe(ac + 1, cc, tc, xc, ec, bc)) {
          return A;
        }
        if (bc + 1 <= ac) {
          return isFnc1 ? A : B;
        }
        if (allLt(bc + 1, cc, tc, xc, ec)) {
          return isFnc1 ? A : B;
        }
        if (allLt(ec + 1, ac, cc, tc, xc, bc)) {
          return E;
        }
        if (allLt(tc + 1, ac, cc, xc, ec, bc)) {
          return T;
        }
        if (allLt(xc + 1, ac, cc, tc, ec, bc)) {
          return X;
        }
        if (allLt(cc + 1, ac, tc, ec, bc)) {
          if (cc < xc) {
            return C;
          }
          if (cc == xc) {
            return xtermFirst(i + k + 1) ? X : C;
          }
        }
      }
    }
  }

  // ---- ASCII ----

  private void encodeAscii() {
    if (numD[i] >= 2) {
      add(130 + (msg[i] - '0') * 10 + (msg[i + 1] - '0'));
      i += 2;
      return;
    }
    int next = lookup();
    if (next != mode) {
      add(LATCHES[next]);
      mode = next;
      return;
    }
    addAll(asciiValues(msg[i]));
    i++;
  }

  /** ASCII に戻ったすぐ後に、すぐまた切り替えないよう1つ（数字なら2つ）を ASCII で表す。 */
  private void encodeOneAscii() {
    if (i == length) {
      return;
    }
    if (numD[i] >= 2) {
      add(130 + (msg[i] - '0') * 10 + (msg[i + 1] - '0'));
      i += 2;
    } else {
      addAll(asciiValues(msg[i]));
      i++;
    }
  }

  // ---- C40・Text・X12 ----

  private static int[] ctxCodewords(List<Integer> values, int count) {
    int[] result = new int[count / 3 * 2];
    for (int k = 0; k + 2 < count; k += 3) {
      int v = values.get(k) * 1600 + values.get(k + 1) * 40 + values.get(k + 2) + 1;
      result[k / 3 * 2] = v / 256;
      result[k / 3 * 2 + 1] = v % 256;
    }
    return result;
  }

  private void encodeCtx() {
    List<Integer> values = new ArrayList<>();
    boolean done = false;
    while (true) {
      if (i == length) {
        break;
      }
      int[] own = ctxValues(msg[i]);
      if (own == null) {
        break;
      }
      int p = values.size();
      if (p % 3 == 0) {
        if (p > 0) {
          int next = lookup();
          if (next != mode) {
            addAll(ctxCodewords(values, p));
            add(UNLATCH);
            if (next != A) {
              add(LATCHES[next]);
            }
            mode = next;
            done = true;
            break;
          }
        }
        if (length - i <= 3 && finishCtx(values)) {
          done = true;
          break;
        }
      }
      for (int value : own) {
        values.add(value);
      }
      i++;
    }
    if (!done) {
      int p = values.size();
      while (p % 3 != 0) {
        i--;
        p -= ctxValues(msg[i]).length;
      }
      addAll(ctxCodewords(values, p));
      add(UNLATCH);
      mode = A;
      if (i != length) {
        encodeOneAscii();
      }
    }
  }

  /** C40・Text・X12 で、残りが3文字以下になったときの終わり方。終えたら true。 */
  private boolean finishCtx(List<Integer> values) {
    int p = values.size();
    int remcws = remaining(cws.size() + p / 3 * 2);
    List<Integer> rest = new ArrayList<>();
    for (int k = i; k < length; k++) {
      int[] own = ctxValues(msg[k]);
      if (own == null) {
        for (int n = 0; n < 4; n++) {
          rest.add(-1);
        }
      } else {
        for (int value : own) {
          rest.add(value);
        }
      }
    }
    if (remcws == 2 && rest.size() == 3) {
      List<Integer> all = new ArrayList<>(values);
      all.addAll(rest);
      addAll(ctxCodewords(all, all.size()));
    } else if (remcws == 2 && rest.size() == 2 && mode != X) {
      List<Integer> all = new ArrayList<>(values);
      all.addAll(rest);
      all.add(SHIFT1);
      addAll(ctxCodewords(all, all.size()));
    } else if (remcws == 2 && rest.size() == 1) {
      addAll(ctxCodewords(values, p));
      add(UNLATCH);
      addAll(asciiValues(msg[i]));
    } else if (remcws == 1 && rest.size() == 1) {
      addAll(ctxCodewords(values, p));
      addAll(asciiValues(msg[i]));
    } else {
      return false;
    }
    mode = A;
    i = length;
    return true;
  }

  // ---- EDIFACT ----

  private static int edifactValue(int c) {
    return c >= 64 ? c - 64 : c;
  }

  private static int[] edifactCodewords(List<Integer> values) {
    int count = values.size();
    int outLength = (int) Math.ceil(count / 4.0 * 3);
    int[] padded = new int[count + 3];
    for (int k = 0; k < count; k++) {
      padded[k] = values.get(k);
    }
    int[] result = new int[(count + 3) / 4 * 3];
    int r = 0;
    for (int k = 0; k < count; k += 4) {
      int v = (padded[k] << 18) | (padded[k + 1] << 12) | (padded[k + 2] << 6) | padded[k + 3];
      result[r++] = (v >> 16) & 255;
      result[r++] = (v >> 8) & 255;
      result[r++] = v & 255;
    }
    int[] trimmed = new int[outLength];
    System.arraycopy(result, 0, trimmed, 0, outLength);
    return trimmed;
  }

  private void encodeEdifact() {
    List<Integer> values = new ArrayList<>();
    while (true) {
      if (i == length || !isE(msg[i])) {
        break;
      }
      int p = values.size();
      if (p % 4 == 0) {
        if (length - i <= 2) {
          int remcws = remaining(cws.size() + p / 4 * 3);
          List<Integer> rest = new ArrayList<>();
          for (int k = i; k < length; k++) {
            for (int value : asciiValues(msg[k])) {
              rest.add(value);
            }
          }
          if ((remcws == 1 || remcws == 2) && rest.size() <= remcws) {
            addAll(edifactCodewords(values));
            for (int value : rest) {
              add(value);
            }
            mode = A;
            i = length;
            break;
          }
        }
        if (lookup() != mode) {
          break;
        }
      }
      values.add(edifactValue(msg[i]));
      i++;
    }
    if (mode != A) {
      int p = values.size();
      int remcws = remaining(cws.size() + p / 4 * 3 - 1) - 1;
      if (p % 4 != 0 || i != length || remcws >= 3) {
        values.add(EDIFACT_UNLATCH);
      }
      addAll(edifactCodewords(values));
      mode = A;
      if (i != length) {
        encodeOneAscii();
      }
    }
  }

  // ---- Base256 ----

  /**
   * Base256 は少なくとも1バイトを入れる。長さ 0 は「シンボルの終わりまで」の意味になるので、空の Base256 は
   * 読み取ると埋め草までを値にしてしまう（BWIPP はここで空の Base256 を作ることがあり、その図柄は正しく読めない）。
   */
  private void encodeBase256() {
    List<Integer> bytes = new ArrayList<>();
    while (i != length && (bytes.isEmpty() || lookup() == mode)) {
      bytes.add(msg[i]);
      i++;
    }
    int p = bytes.size();
    int start = cws.size();
    int remcws = remaining(start + p) - 1;
    List<Integer> values = new ArrayList<>();
    if (remcws == 0 && i == length) {
      values.add(0);
    } else if (p < 250) {
      values.add(p);
    } else {
      values.add(p / 250 + 249);
      values.add(p % 250);
    }
    values.addAll(bytes);
    for (int k = 0; k < values.size(); k++) {
      int v = (start + k + 1) * 149 % 255 + 1 + values.get(k);
      add(v >= 256 ? v - 256 : v);
    }
    mode = A;
  }
}
