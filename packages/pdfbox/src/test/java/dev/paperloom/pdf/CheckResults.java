package dev.paperloom.pdf;

import java.util.ArrayList;
import java.util.List;

/** {@link LibraryCheck} の確認の結果（通った数と、失敗の一覧）。確認のまとまりが1つずつ足していく。 */
final class CheckResults {

  private final List<String> failures = new ArrayList<>();
  private int passed;

  /** actual が expected と等しければ通ったものとし、違えば name と値を失敗に足す。 */
  void check(String name, Object actual, Object expected) {
    if (expected.equals(actual)) {
      passed++;
    } else {
      fail(name + "：期待 " + expected + "、実際 " + actual);
    }
  }

  /** 例外になることを確かめる確認などで、通ったことだけを数える。 */
  void pass() {
    passed++;
  }

  void fail(String message) {
    failures.add(message);
  }

  int passed() {
    return passed;
  }

  List<String> failures() {
    return List.copyOf(failures);
  }
}
