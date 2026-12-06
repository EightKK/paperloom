package dev.paperloom.pdf.barcode;

import dev.paperloom.pdf.barcode.Gs1Syntax.Part;
import dev.paperloom.pdf.barcode.Gs1Syntax.Rule;
import java.util.List;
import java.util.Optional;

/**
 * GS1 の値の検査。BWIPP の gs1process の検査（lint）と同じものを、同じ順で確かめる。
 *
 * <ol>
 *   <li>AI ごとに、表にある AI か、データの長さ、部分ごとの文字の集合と検査
 *   <li>同じ AI が違うデータで繰り返されていないか、一緒に使えない AI、必要な AI（{@link Gs1Combinations}）
 * </ol>
 */
final class Gs1Lint {

  private Gs1Lint() {}

  /**
   * @param checkRequisites 必要な AI がそろっているかも確かめるか
   * @throws BarcodeException 受け付けない値のとき。どの AI の何が問題かを書く
   */
  static void check(List<Gs1.Element> elements, boolean checkRequisites, Gs1Syntax syntax) {
    for (Gs1.Element element : elements) {
      Rule rule = syntax.rule(element.ai())
          .orElseThrow(() -> new BarcodeException("AI (" + element.ai() + ") は GS1 の AI ではありません"));
      checkData(element.ai(), element.data(), rule.parts());
    }
    Gs1Combinations.check(elements, checkRequisites, syntax);
  }

  /** データを部分に分けて確かめる。部分は前から順に、最大の文字数まで取る（BWIPP と同じ分け方）。 */
  private static void checkData(String ai, String data, List<Part> parts) {
    int minLength = parts.stream().filter(part -> !part.optional()).mapToInt(Part::min).sum();
    int maxLength = parts.stream().mapToInt(Part::max).sum();
    if (data.length() < minLength) {
      throw invalid(ai, data, "短すぎます（" + minLength + " 文字以上にしてください）");
    }
    if (data.length() > maxLength) {
      throw invalid(ai, data, "長すぎます（" + maxLength + " 文字までにしてください）");
    }
    // 全体の長さが最大の文字数の合計以下なので、部分に分けた後にデータが余ることはない。
    int position = 0;
    for (Part part : parts) {
      int end = Math.min(position + part.max(), data.length());
      String component = data.substring(position, end);
      position = end;
      if (component.isEmpty() && part.optional()) {
        continue;
      }
      if (component.length() < part.min()) {
        throw invalid(ai, data, "「" + component + "」の部分が短すぎます（" + part.min() + " 文字以上にしてください）");
      }
      for (Gs1Linter linter : part.checks()) {
        Optional<String> problem = linter.check(component);
        if (problem.isPresent()) {
          throw invalid(ai, data, problem.get());
        }
      }
    }
  }

  private static BarcodeException invalid(String ai, String data, String problem) {
    return new BarcodeException("AI (" + ai + ") のデータ「" + data + "」は使えません。" + problem);
  }
}
