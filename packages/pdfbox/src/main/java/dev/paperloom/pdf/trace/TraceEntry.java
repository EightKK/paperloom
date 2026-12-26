package dev.paperloom.pdf.trace;

import dev.paperloom.pdf.draw.canvas.Rect;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 描いたもの（描かなかったもの）1件の記録。項目の意味は schema/render-trace.schema.json と同じ。
 * その部品に当てはまらない項目は null（JSON には書かない）。
 *
 * @param path 帳票定義の中の場所（JSON Pointer）
 * @param type 部品の type か、headerCell・groupHeader・cell・emptyText・background・watermark・pageNumber
 * @param componentId 部品の id（表のセルでは表の id）
 * @param position どのページ・件・部・面か
 * @param rowIndex 表の行のセルで、一覧の何行目か（0 から）
 * @param continued 前のページの続き（分けた部品の続きと、繰り返した見出し）か
 * @param hiddenReason 描かなかった理由。描いたものでは null
 * @param sourceField 値の参照元（field）
 * @param values 値と描いた文字。値を記録しない指定では null
 * @param boundsMm 用紙の左上からの、回した後の外接矩形（印字位置の補正は含まない）。描いたのに1つの枠に決まらないもの
 *     （複数のページに分かれる stack・spacer）と、描かなかったものでは null
 * @param fontPt 実際に描いた文字の大きさ（縮めた後）
 * @param overflowMm 枠からはみ出した長さ
 */
public record TraceEntry(
    String path,
    String type,
    String componentId,
    Position position,
    Integer rowIndex,
    boolean continued,
    HiddenReason hiddenReason,
    String sourceField,
    Values values,
    Rect boundsMm,
    Double fontPt,
    Overflow overflowMm) {

  /**
   * どこに描いたか。
   *
   * @param page PDF の何ページ目か（1 から）
   * @param recordIndex 印字データの何件目か（0 から）
   * @param copyId 複写式の部の id。複写式でなければ null
   * @param slotIndex ラベル用紙の何番目の面か（0 から）。ラベル用紙でなければ null
   */
  public record Position(int page, int recordIndex, String copyId, Integer slotIndex) {}

  /**
   * 印字データの値と、描いた文字。
   *
   * @param value 書式を当てる前の値（String・Number・Boolean・null）。参照元（sourceField）がなければ使わない
   * @param displayText 描いた文字か、バーコードにした値。文字を描かない部品と、描かなかったものでは null
   */
  public record Values(Object value, String displayText) {}

  /**
   * はみ出した長さ（mm）。収まっていれば 0。
   *
   * @param height 縦。横だけを測る row では null
   */
  public record Overflow(double width, Double height) {}

  /** 描かなかった理由。 */
  public enum HiddenReason {
    /** when を満たさない。 */
    CONDITION("condition"),
    /** 親の部品を描かない。 */
    PARENT_HIDDEN("parentHidden"),
    /** hideRepeated で、前の行と同じ値を隠した。 */
    REPEATED("repeated"),
    /** 横に結合したセルの範囲に入る列。 */
    MERGED("merged"),
    /** 値が空。 */
    EMPTY_VALUE("emptyValue"),
    /** 印刷しない下地。 */
    NOT_PRINTED("notPrinted"),
    /** 描けない値や画像（代わりの印を描いた）。 */
    RENDER_ERROR("renderError");

    private final String json;

    HiddenReason(String json) {
      this.json = json;
    }

    /** JSON に書く名前。 */
    public String json() {
      return json;
    }
  }

  /** 描いたか。 */
  public boolean visible() {
    return hiddenReason == null;
  }

  Map<String, Object> toMap() {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("path", path);
    json.put("type", type);
    putIfPresent(json, "componentId", componentId);
    json.put("page", position.page());
    json.put("recordIndex", position.recordIndex());
    putIfPresent(json, "copyId", position.copyId());
    putIfPresent(json, "slotIndex", position.slotIndex());
    putIfPresent(json, "rowIndex", rowIndex);
    putIfPresent(json, "continued", continued ? true : null);
    json.put("visible", visible());
    putIfPresent(json, "hiddenReason", visible() ? null : hiddenReason.json());
    putIfPresent(json, "sourceField", sourceField);
    if (values != null) {
      if (sourceField != null) {
        json.put("value", values.value());
      }
      putIfPresent(json, "displayText", values.displayText());
    }
    if (visible()) {
      json.put("boundsMm", boundsMm == null ? null : boundsMap());
    }
    putIfPresent(json, "fontPt", fontPt == null ? null : rounded(fontPt, 100));
    putIfPresent(json, "overflowMm", overflowMm == null ? null : overflowMap());
    return json;
  }

  private Map<String, Object> boundsMap() {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("x", roundedMm(boundsMm.x()));
    json.put("y", roundedMm(boundsMm.y()));
    json.put("width", roundedMm(boundsMm.width()));
    json.put("height", roundedMm(boundsMm.height()));
    return json;
  }

  private Map<String, Object> overflowMap() {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("width", roundedMm(overflowMm.width()));
    putIfPresent(json, "height", overflowMm.height() == null ? null : roundedMm(overflowMm.height()));
    return json;
  }

  static void putIfPresent(Map<String, Object> json, String name, Object value) {
    if (value != null) {
      json.put(name, value);
    }
  }

  /** ブラウザの記録と同じく 0.001mm 単位にする。 */
  private static double roundedMm(double value) {
    return rounded(value, 1000);
  }

  private static double rounded(double value, double scale) {
    return Math.round(value * scale) / scale;
  }
}
