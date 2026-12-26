package dev.paperloom.pdf.pagination;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.pagination.RenderPage.RenderLabel;
import dev.paperloom.pdf.values.RenderScope;
import dev.paperloom.pdf.values.RenderScope.CopyScope;
import dev.paperloom.pdf.values.RenderScope.PageScope;
import dev.paperloom.pdf.values.RenderScope.RecordPosition;
import dev.paperloom.pdf.values.RunningTotals;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 印字データの一覧から、描画するページの一覧を作る。core の pagination/paginate.ts・label-sheet-pages.ts・
 * page-scope.ts と同じ規則。
 * flow の帳票は1件（複写式なら1部）を1つの RenderPage にし、改ページは描くときに決める（FlowLayout）。
 */
public final class Paginator {

  private Paginator() {}

  /**
   * @param labelSkip labelSheet の帳票で、1枚目の用紙の使用済みの面の数。その面を飛ばして並べる
   */
  public static List<RenderPage> paginate(
      FormDefinition definition, List<FormData> records, int labelSkip) {
    String mode = definition.mode();
    if ("labelSheet".equals(mode)) {
      return labelSheetPages(definition, records, labelSkip);
    }
    List<RenderPage> pages = new ArrayList<>();
    List<CopyScope> copies = copiesOf(definition);
    RunningTotals totals = new RunningTotals();
    for (int index = 0; index < records.size(); index++) {
      RecordPosition record = new RecordPosition(index + 1, records.size());
      for (CopyScope copy : copies) {
        pages.addAll(recordPages(definition, records.get(index), record, copy, totals));
      }
    }
    return pages;
  }

  /**
   * fixedTable に描く1ページの行数。fixedRows の帳票では rowsPerPage、ほかのページの分け方では 0（fixedTable は
   * fixedRows の帳票にだけ置ける）。検証で表のはみ出しを測るときと、描くときに同じ値を使う。
   */
  public static int fixedTableRows(JsonObject pagination) {
    return "fixedRows".equals(pagination.string("mode")) ? pagination.integer("rowsPerPage", 0) : 0;
  }

  /**
   * 複写式（copies）の部の一覧。copies がない帳票では、部の区別がない1部（null）だけを返す。
   * 1件の印字データを部の数だけ続けて描く（1件目の全部、2件目の全部、…の順）。
   */
  static List<CopyScope> copiesOf(FormDefinition definition) {
    List<JsonObject> copies = definition.copies();
    if (copies.isEmpty()) {
      return Collections.singletonList(null);
    }
    List<CopyScope> result = new ArrayList<>();
    for (int index = 0; index < copies.size(); index++) {
      JsonObject copy = copies.get(index);
      result.add(new CopyScope(copy.string("id"), copy.string("label"), index + 1, copies.size()));
    }
    return result;
  }

  private static List<RenderPage> recordPages(
      FormDefinition definition, FormData data, RecordPosition record, CopyScope copy, RunningTotals totals) {
    if ("flow".equals(definition.mode())) {
      // ページの分け方は描くときに決まる（FlowLayout）。ここでは1件分の値だけを渡す。
      return List.of(new RenderPage(scopeOf(definition, data, record, null, copy, totals), List.of()));
    }
    if (!"fixedRows".equals(definition.mode())) {
      PageScope page = new PageScope(1, 1, null, List.of(), 0);
      return List.of(new RenderPage(scopeOf(definition, data, record, page, copy, totals), List.of()));
    }
    JsonObject pagination = definition.pagination();
    String list = pagination.string("list");
    int rowsPerPage = pagination.integer("rowsPerPage", 1);
    List<List<Map<String, Object>>> chunks =
        splitIntoPages(data.lists().getOrDefault(list, List.of()), rowsPerPage);
    List<RenderPage> pages = new ArrayList<>();
    for (int index = 0; index < chunks.size(); index++) {
      PageScope page = new PageScope(index + 1, chunks.size(), list, chunks.get(index), index * rowsPerPage);
      pages.add(new RenderPage(scopeOf(definition, data, record, page, copy, totals), List.of()));
    }
    return pages;
  }

  /**
   * ラベル用紙のページ。1件の印字データを1枚のラベルにし、用紙1枚の面の数ずつページに分ける。
   * $page.number・$page.count は用紙の何枚目か、$record.number は何件目かを表す。
   */
  private static List<RenderPage> labelSheetPages(
      FormDefinition definition, List<FormData> records, int labelSkip) {
    LabelGrid grid = LabelGrid.of(definition.pagination());
    int perSheet = grid.perSheet();
    int skip = Math.min(Math.max(labelSkip, 0), perSheet - 1);
    // 複写式なら、1件を部の数だけ続けて並べる。
    List<CopyScope> copies = copiesOf(definition);
    int entryCount = records.size() * copies.size();
    int sheetCount = (int) Math.ceil((entryCount + skip) / (double) perSheet);
    List<List<RenderLabel>> sheets = new ArrayList<>();
    RunningTotals totals = new RunningTotals();
    for (int sheet = 0; sheet < sheetCount; sheet++) {
      sheets.add(new ArrayList<>());
    }
    for (int entry = 0; entry < entryCount; entry++) {
      int index = entry / copies.size();
      int slot = entry + skip;
      int sheetIndex = slot / perSheet;
      PageScope page = new PageScope(sheetIndex + 1, sheetCount, null, List.of(), 0);
      RecordPosition record = new RecordPosition(index + 1, records.size());
      CopyScope copy = copies.get(entry % copies.size());
      RenderScope scope = scopeOf(definition, records.get(index), record, page, copy, totals);
      int slotIndex = slot % perSheet;
      double[] position = grid.positionOf(slotIndex);
      sheets.get(sheetIndex).add(new RenderLabel(slotIndex, position[0], position[1], scope));
    }
    List<RenderPage> pages = new ArrayList<>();
    for (List<RenderLabel> labels : sheets) {
      if (!labels.isEmpty()) {
        pages.add(new RenderPage(labels.get(0).scope(), List.copyOf(labels)));
      }
    }
    return pages;
  }

  /**
   * @param totals 合計・繰越の累計。一覧の List ごとに覚えるので、1回の呼び出しのすべてのページで共有する
   */
  private static RenderScope scopeOf(
      FormDefinition definition,
      FormData data,
      RecordPosition record,
      PageScope page,
      CopyScope copy,
      RunningTotals totals) {
    return new RenderScope(
        data.values(), data.lists(), definition.texts(), record, page, copy, definition.detailConditions(), totals);
  }

  /** 行を決まった数ずつに分ける。行が0件でも、様式を印刷できるように空のページを1つ返す。 */
  static List<List<Map<String, Object>>> splitIntoPages(
      List<Map<String, Object>> rows, int rowsPerPage) {
    if (rows.isEmpty()) {
      return List.of(List.of());
    }
    List<List<Map<String, Object>>> pages = new ArrayList<>();
    for (int start = 0; start < rows.size(); start += rowsPerPage) {
      pages.add(rows.subList(start, Math.min(start + rowsPerPage, rows.size())));
    }
    return pages;
  }
}
