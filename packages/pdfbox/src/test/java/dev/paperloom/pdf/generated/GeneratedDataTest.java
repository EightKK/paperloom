package dev.paperloom.pdf.generated;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.definition.DefinitionLoader;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.validation.PaperloomValidator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * npm run generate-types が作った record（DeliveryNoteData）を使う。コンパイルが通り、toFormData() の結果が
 * 帳票定義の印字データの検証に通ることで、生成した型が正しいことを確かめる（core のテストが、置いてある型と
 * 作り直した型が同じであることを確かめる）。
 */
class GeneratedDataTest {

  @Test
  void 生成した型の値は印字データの検証に通る() {
    FormDefinition definition =
        DefinitionLoader.load(
            ParityCases.directory()
                .getParent()
                .getParent()
                .resolve("examples/business-app/forms/definitions/delivery-note-v1.json"));
    DeliveryNoteData data =
        new DeliveryNoteData(
            new DeliveryNoteData.Values(
                "東和自動車工業 株式会社", "株式会社 三ツ星精工", null, null, "DN-261204-072", LocalDate.of(2026, 12, 4), null, null),
            List.of(new DeliveryNoteData.LinesRow(1, "NTC-10K-3435", null, null, new BigDecimal("1250"), "個")));
    assertEquals(List.of(), PaperloomValidator.validateRecords(definition, List.of(data.toFormData())));
    assertEquals("2026-12-04", data.toFormData().values().get("deliveryDate"));
  }

  @Test
  void Javaで使えない名前や重なる名前の項目と一覧も_元の名前の印字データにする() {
    // FormData は、Java で使えない名前（toString・class など）や、生成する名前と重なる名前（values・toFormData・
    // 大文字と小文字だけが違う item と Item）を集めた帳票定義から作った record（コンパイルが通ることも確かめる）。
    FormData data =
        new FormData(
            new FormData.Values("a", 1, "b", "c", "d", LocalDate.of(2026, 12, 4)),
            List.of(new FormData.ValuesRow("e")),
            List.of(new FormData.ToFormDataRow("f")),
            List.of(new FormData.ItemRow("g")),
            List.of(new FormData.ItemRow_(2)),
            null);
    dev.paperloom.pdf.definition.FormData formData = data.toFormData();
    assertEquals(
        Map.of("toString", "a", "hashCode", 1, "class", "b", "class_", "c", "valueMap", "d", "wait", "2026-12-04"),
        formData.values());
    assertEquals(
        Map.of(
            "values", List.of(Map.of("getClass", "e")),
            "toFormData", List.of(Map.of("x", "f")),
            "item", List.of(Map.of("a", "g")),
            "Item", List.of(Map.of("b", 2)),
            "valueMap", List.of()),
        formData.lists());
  }
}
