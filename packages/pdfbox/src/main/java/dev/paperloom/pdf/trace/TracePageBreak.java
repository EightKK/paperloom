package dev.paperloom.pdf.trace;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 改ページ1つの記録。
 *
 * @param page この改ページで始まるページ（PDF の何ページ目か。1 から）
 * @param recordIndex 印字データの何件目か（0 から）
 * @param copyId 複写式の部の id。複写式でなければ null
 * @param reason 改ページの理由
 * @param path 改ページの原因になった部品の場所。flow の帳票の、部品による改ページでなければ null
 * @param rowIndex 表の途中の改ページで、このページの最初の行が一覧の何行目か（0 から）。それ以外では null
 * @param relaxedRules 表の改ページで守れなかった、同じページに置く指定。なければ空
 */
public record TracePageBreak(
    int page, int recordIndex, String copyId, Reason reason, String path, Integer rowIndex, List<String> relaxedRules) {

  /** 改ページの理由。 */
  public enum Reason {
    /** 次の件。 */
    RECORD("record"),
    /** 次の部（複写式）。 */
    COPY("copy"),
    /** 1ページの行数（fixedRows）。 */
    ROWS_PER_PAGE("rowsPerPage"),
    /** ラベル用紙の面を使い切った。 */
    SHEET_FULL("sheetFull"),
    /** ページの残りに入らない（flow）。 */
    NO_SPACE("noSpace"),
    /** 1ページより高い部品や行の続き（flow）。 */
    TALL_CONTENT("tallContent"),
    /** 空白がページの境を越えた（flow）。 */
    SPACER("spacer"),
    /** 表の改ページの指定（group の pageBreak、rowBreaks の pageBreakBefore）。 */
    FORCED("forced");

    private final String json;

    Reason(String json) {
      this.json = json;
    }

    /** JSON に書く名前。 */
    public String json() {
      return json;
    }
  }

  Map<String, Object> toMap() {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("page", page);
    json.put("recordIndex", recordIndex);
    TraceEntry.putIfPresent(json, "copyId", copyId);
    json.put("reason", reason.json());
    TraceEntry.putIfPresent(json, "path", path);
    TraceEntry.putIfPresent(json, "rowIndex", rowIndex);
    TraceEntry.putIfPresent(json, "relaxedRules", relaxedRules.isEmpty() ? null : relaxedRules);
    return json;
  }
}
