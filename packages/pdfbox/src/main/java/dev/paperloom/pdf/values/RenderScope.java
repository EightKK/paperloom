package dev.paperloom.pdf.values;

import dev.paperloom.pdf.json.JsonObject;
import java.util.List;
import java.util.Map;

/**
 * 1ページ（ラベル用紙では1枚のラベル）を描くときに参照できる値の集まり。core の values/render-scope.ts と同じもの。
 *
 * @param values 1枚に1つずつある項目の値
 * @param lists 明細などの一覧
 * @param texts 帳票定義の texts（名前を付けた文言）
 * @param record まとめて印刷するときの、何件目か（1から）と全件数
 * @param page ページの情報。flow の帳票では null（改ページは描くときに決まるので、$page の参照は使えない。
 *     ページ番号は FlowDrawer が用紙の余白に描く）
 * @param copy 複写式（copies）の帳票で、いま描いている部。copies がなければ null
 * @param detailConditions 一覧の名前と、その一覧の明細の行の条件（inputs.lists の detailWhen）。
 *     条件のある一覧は、満たす行だけを合計と件数に数える
 * @param runningTotals 合計（$list.一覧.sum）と繰越（$page.carriedSum）に使う累計。Paginator が1回の呼び出しに
 *     1つ作り、すべてのページで共有する
 */
public record RenderScope(
    Map<String, Object> values,
    Map<String, List<Map<String, Object>>> lists,
    Map<String, String> texts,
    RecordPosition record,
    PageScope page,
    CopyScope copy,
    Map<String, JsonObject> detailConditions,
    RunningTotals runningTotals) {

  /** 累計をほかのページと共有しない scope（結果は同じで、合計を参照のたびに数える）。 */
  public RenderScope(
      Map<String, Object> values,
      Map<String, List<Map<String, Object>>> lists,
      Map<String, String> texts,
      RecordPosition record,
      PageScope page,
      CopyScope copy,
      Map<String, JsonObject> detailConditions) {
    this(values, lists, texts, record, page, copy, detailConditions, new RunningTotals());
  }

  /** 明細の行の条件のない scope。 */
  public RenderScope(
      Map<String, Object> values,
      Map<String, List<Map<String, Object>>> lists,
      Map<String, String> texts,
      RecordPosition record,
      PageScope page,
      CopyScope copy) {
    this(values, lists, texts, record, page, copy, Map.of());
  }

  /**
   * 複写式の部。
   *
   * @param id 部の名前（copies の id）
   * @param label 部の表示名
   * @param number 何部目か（1から）
   * @param count 部数
   */
  public record CopyScope(String id, String label, int number, int count) {}

  /** まとめて印刷するときの位置。 */
  public record RecordPosition(int number, int count) {}

  /**
   * ページの情報。
   *
   * @param list fixedRows のとき、ページに分けた一覧の名前（それ以外は null）
   * @param rows このページに描く行
   * @param firstRowIndex このページの最初の行が、一覧全体の何番目か（0から）
   */
  public record PageScope(
      int number, int count, String list, List<Map<String, Object>> rows, int firstRowIndex) {}
}
