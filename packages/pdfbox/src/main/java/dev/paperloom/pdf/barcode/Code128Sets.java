package dev.paperloom.pdf.barcode;

import java.util.ArrayList;
import java.util.List;

/**
 * Code 128 のコードセット A・B・C の選び方。画面（bwip-js）と同じバーにするため、BWIPP の code128 の既定の手順
 * （legacy encoder）をそのまま移している。
 *
 * <p>規格（JIS X 0504 附属書）の「シンボルの長さを最小にする規則」とおおむね同じだが、GS1-128 の FNC1 の扱いが違う。
 * コードセット C では数字を2桁ずつ表し、FNC1 もそのまま入れられる。ただし2桁の組は FNC1 をまたげないので、
 * FNC1 を「C のまま続けられる」と数えるのは、それまでの数字が偶数個のときだけにする。これを数えずに FNC1 をまたいで
 * 数字を数えると、C に切り替えても1桁余って戻り、また切り替える、を繰り返して終わらなくなる。
 */
final class Code128Sets {

  /** 入力の中で FNC1 を表す値（文字ではない）。 */
  static final int FNC1_MARK = -1;

  private static final int SET_A = 0;
  private static final int SET_B = 1;
  private static final int SET_C = 2;
  private static final int[] START = {103, 104, 105};
  private static final int CODE_A = 101;
  private static final int CODE_B = 100;
  private static final int CODE_C = 99;
  private static final int SHIFT = 98;
  private static final int FNC1 = 102;
  /** 次に A だけ・B だけの文字が現れるまでの距離の、見つからないときの値（BWIPP と同じ）。 */
  private static final int NONE = 9999;

  private final List<Integer> items;
  /** その位置から、コードセット C で続けて表せる文字の数（FNC1 は2と数える）。BWIPP の numsAtEven。 */
  private final int[] digitRun;
  /** その位置から、次の A だけで表せる文字（制御文字）までの距離。 */
  private final int[] nextAOnly;
  /** その位置から、次の B だけで表せる文字（小文字など）までの距離。 */
  private final int[] nextBOnly;
  private final List<Integer> codes = new ArrayList<>();
  private int set;
  private int index;

  private Code128Sets(List<Integer> items) {
    this.items = items;
    this.digitRun = digitRuns(items);
    this.nextAOnly = distances(items, true);
    this.nextBOnly = distances(items, false);
  }

  /** 文字の並びをコードの並びにする（スタートを含み、チェックとストップを含まない）。 */
  static List<Integer> encode(List<Integer> items) {
    Code128Sets sets = new Code128Sets(items);
    sets.start();
    while (sets.index < items.size()) {
      sets.step();
    }
    return sets.codes;
  }

  /**
   * 数字の続きを、後ろから数える。FNC1 は、そこまでの数字が偶数個のとき（C の2桁の組の切れ目）だけ続きに入れる。
   * even は偶数個の位置から見た数、odd は奇数個の位置から見た数（BWIPP の numsAtEven・numsAtOdd）。
   */
  private static int[] digitRuns(List<Integer> items) {
    int[] even = new int[items.size() + 1];
    int[] odd = new int[items.size() + 1];
    for (int position = items.size() - 1; position >= 0; position--) {
      int item = items.get(position);
      if (item == FNC1_MARK) {
        even[position] = 2 + even[position + 1];
      } else if (isDigit(item)) {
        even[position] = 1 + odd[position + 1];
        odd[position] = 1 + even[position + 1];
      }
    }
    return even;
  }

  private static int[] distances(List<Integer> items, boolean aOnly) {
    int[] distance = new int[items.size() + 1];
    distance[items.size()] = NONE;
    for (int position = items.size() - 1; position >= 0; position--) {
      int item = items.get(position);
      distance[position] = (aOnly ? isAOnly(item) : isBOnly(item)) ? 0 : distance[position + 1] + 1;
    }
    return distance;
  }

  private void start() {
    int run = items.isEmpty() ? -1 : digitRun[0];
    if (items.size() == 2 && run == 2 || run >= 4) {
      set = SET_C;
    } else {
      set = !items.isEmpty() && aBeforeB(0) ? SET_A : SET_B;
    }
    codes.add(START[set]);
  }

  /** 1文字（C では2桁）か、切り替え・シフトを1つ進める。 */
  private void step() {
    int item = items.get(index);
    if (set != SET_C && digitRun[index] >= 4 && item != FNC1_MARK) {
      // 数字が4つ以上続く。偶数個ならその前で、奇数個なら1つ今のセットで表してから C にする。
      if (digitRun[index] % 2 == 0) {
        latch(SET_C);
        return;
      }
      codes.add(codeIn(set, item));
      index++;
      if (digitRun[index] >= 4) {
        latch(SET_C);
        return;
      }
      // 奇数個の数字の続きの後には、必ず数字がある（BWIPP と同じく、続けて次の文字の規則を確かめる）。
      if (index == items.size()) {
        return;
      }
      item = items.get(index);
    }
    if (set == SET_B && isAOnly(item)) {
      shiftOrLatch(SET_A, item, index < items.size() - 1 && bBeforeA(index + 1));
    } else if (set == SET_A && isBOnly(item)) {
      shiftOrLatch(SET_B, item, index < items.size() - 1 && aBeforeB(index + 1));
    } else if (set == SET_C && digitRun[index] < 2 && item >= 0) {
      latch(aBeforeB(index) ? SET_A : SET_B);
    } else {
      encodeCurrent(item);
    }
  }

  /** 1文字だけ別のセットにすればよいならシフト、そうでなければそのセットに切り替える。 */
  private void shiftOrLatch(int other, int item, boolean shifts) {
    if (shifts) {
      codes.add(SHIFT);
      codes.add(codeIn(other, item));
      index++;
    } else {
      latch(other);
    }
  }

  private void latch(int next) {
    codes.add(
        switch (next) {
          case SET_A -> CODE_A;
          case SET_B -> CODE_B;
          default -> CODE_C;
        });
    set = next;
  }

  private void encodeCurrent(int item) {
    if (set != SET_C || item == FNC1_MARK) {
      codes.add(codeIn(set, item));
      index++;
      return;
    }
    codes.add((item - '0') * 10 + (items.get(index + 1) - '0'));
    index += 2;
  }

  private boolean aBeforeB(int position) {
    return nextAOnly[position] < nextBOnly[position];
  }

  private boolean bBeforeA(int position) {
    return nextBOnly[position] < nextAOnly[position];
  }

  private static int codeIn(int set, int item) {
    if (item == FNC1_MARK) {
      return FNC1;
    }
    return set == SET_A && item < 32 ? item + 64 : item - 32;
  }

  /** コードセット A でだけ表せる文字（制御文字）。 */
  private static boolean isAOnly(int item) {
    return item >= 0 && item < 32;
  }

  /** コードセット B でだけ表せる文字（小文字・記号の一部・DEL）。 */
  private static boolean isBOnly(int item) {
    return item >= 96;
  }

  private static boolean isDigit(int item) {
    return item >= '0' && item <= '9';
  }
}
