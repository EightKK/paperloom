package dev.paperloom.pdf.trace;

import dev.paperloom.pdf.json.JsonText;
import dev.paperloom.pdf.values.ScalarValues;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 帳票1つを描いた記録（ADR 0009）。どのページのどこに何を描いたかを、ブラウザ（@paperloom/vue の collectRenderTrace）と
 * 同じ形（schema/render-trace.schema.json）で持つ。帳票のテストと、2つの描き方の突き合わせに使う。
 *
 * @param formId 帳票の id
 * @param formVersion 帳票定義の版
 * @param jobIndex 1つの PDF にまとめた帳票の何番目か（0 から）
 * @param includesValues 印字データの値と、描いた文字を記録したか
 * @param pageCount この帳票のページ数
 * @param pageBreaks 改ページの一覧
 * @param entries 描いたもの（描かなかったもの）の一覧。並び順に意味はない
 */
public record RenderTrace(
    String formId,
    int formVersion,
    int jobIndex,
    boolean includesValues,
    int pageCount,
    List<TracePageBreak> pageBreaks,
    List<TraceEntry> entries) {

  /** 記録の形式の版。 */
  public static final int VERSION = 1;

  /** 記録の JSON。 */
  public String toJson() {
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("traceVersion", VERSION);
    json.put("renderer", "java");
    json.put("formId", formId);
    json.put("formVersion", formVersion);
    json.put("jobIndex", jobIndex);
    json.put("includesValues", includesValues);
    json.put("pageCount", pageCount);
    json.put("pageBreaks", pageBreaks.stream().map(TracePageBreak::toMap).toList());
    json.put("entries", entries.stream().map(TraceEntry::toMap).toList());
    return write(json);
  }

  private static String write(Object value) {
    return switch (value) {
      case null -> "null";
      case Map<?, ?> map ->
          map.entrySet().stream()
              .map(entry -> JsonText.quote((String) entry.getKey()) + ":" + write(entry.getValue()))
              .collect(Collectors.joining(",", "{", "}"));
      case List<?> list -> list.stream().map(RenderTrace::write).collect(Collectors.joining(",", "[", "]"));
      case String text -> JsonText.quote(text);
      default -> ScalarValues.toJsString(value);
    };
  }
}
