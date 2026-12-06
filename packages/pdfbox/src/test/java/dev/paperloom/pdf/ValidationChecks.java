package dev.paperloom.pdf;

import static dev.paperloom.pdf.CheckDefinitions.object;

import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.validation.PaperloomValidator;
import java.util.List;

/** {@link LibraryCheck} の確認のうち、帳票定義の検証（決まったコードで問題を知らせる）。 */
final class ValidationChecks {

  private ValidationChecks() {}

  /** 検証：帳票定義の形式の規則で問題を見つけ、決まったコードで知らせる。 */
  static void validation(CheckResults results) {
    FormDefinition definition =
        new FormDefinition(
            object(
                "{\"formatVersion\":1,\"id\":\"check\",\"version\":1,\"title\":\"確認\","
                    + "\"paper\":{\"widthMm\":210,\"heightMm\":297,\"marginMm\":10},"
                    + "\"pagination\":{\"mode\":\"single\"},\"inputs\":{},"
                    + "\"background\":{\"src\":\"images/base.svg\"},"
                    + "\"body\":{\"type\":\"box\",\"children\":["
                    + "{\"type\":\"text\",\"field\":\"$copy.label\",\"xMm\":0,\"yMm\":0,\"widthMm\":50,\"heightMm\":10},"
                    + "{\"type\":\"text\",\"text\":\"縦\",\"writingMode\":\"vertical\",\"cells\":{\"count\":3},"
                    + "\"xMm\":0,\"yMm\":20,\"widthMm\":10,\"heightMm\":30}]}}"));
    List<String> codes =
        PaperloomValidator.validateDefinition(definition).stream()
            .map(issue -> issue.code())
            .sorted()
            .toList();
    results.check(
        "検証のコード",
        codes,
        List.of("layout.background_margin", "layout.vertical_text_cells", "reference.copy_value_not_available"));
  }
}
