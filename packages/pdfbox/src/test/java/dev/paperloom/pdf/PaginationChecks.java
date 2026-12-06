package dev.paperloom.pdf;

import static dev.paperloom.pdf.CheckDefinitions.definition;
import static dev.paperloom.pdf.CheckDefinitions.object;

import dev.paperloom.pdf.definition.FormData;
import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.pagination.Paginator;
import dev.paperloom.pdf.pagination.RenderPage;
import dev.paperloom.pdf.values.RenderScope;
import dev.paperloom.pdf.values.ValueResolver;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** {@link LibraryCheck} の確認のうち、ページ分けと、ページごとの値（頁計・繰越・ページ番号）と複写式の部。 */
final class PaginationChecks {

  private PaginationChecks() {}

  static void references(CheckResults results) {
    List<Map<String, Object>> rows = new ArrayList<>();
    for (int index = 1; index <= 25; index++) {
      rows.add(Map.of("amount", index * 100));
    }
    FormDefinition definition = definition("{\"mode\":\"fixedRows\",\"list\":\"lines\",\"rowsPerPage\":10}");
    List<RenderPage> pages =
        Paginator.paginate(definition, List.of(new FormData(Map.of("title", "x"), Map.of("lines", rows))), 0);
    RenderScope second = pages.get(1).scope();
    results.check("頁計", ValueResolver.resolve("$page.sum.amount", second), 15500.0);
    results.check("繰越", ValueResolver.resolve("$page.carriedSum.amount", second), 5500.0);
    results.check("一覧の行数", ValueResolver.resolve("$list.lines.count", second), 25);
    results.check("ページ番号", ValueResolver.resolve("$page.number", second), 2);
    results.check("文言", ValueResolver.resolve("$text.honorific", second), "様");
    results.check("見出しの文言", ValueResolver.resolveLabel("$text.honorific", Map.of("honorific", "様")), "様");
  }

  static void pagination(CheckResults results) {
    FormDefinition fixedRows = definition("{\"mode\":\"fixedRows\",\"list\":\"lines\",\"rowsPerPage\":10}");
    results.check("行が0件でも1ページ",
        Paginator.paginate(fixedRows, List.of(new FormData(Map.of(), Map.of())), 0).size(), 1);
    FormDefinition sheet =
        definition("{\"mode\":\"labelSheet\",\"columns\":2,\"rows\":3,\"labelWidthMm\":90,\"labelHeightMm\":40,\"offsetXMm\":10,\"offsetYMm\":20}");
    List<FormData> records = new ArrayList<>();
    for (int index = 0; index < 7; index++) {
      records.add(new FormData(Map.of(), Map.of()));
    }
    List<RenderPage> pages = Paginator.paginate(sheet, records, 4);
    results.check("使用済みの面を飛ばした用紙の枚数", pages.size(), 2);
    results.check("1枚目のラベルの数", pages.get(0).labels().size(), 2);
    results.check("5面目の位置", pages.get(0).labels().get(0).xMm() + "," + pages.get(0).labels().get(0).yMm(), "10.0,100.0");
  }

  /** 複写式：1件を部の数だけ描き、部ごとに $copy.* が決まる。 */
  static void copies(CheckResults results) {
    FormDefinition definition =
        new FormDefinition(
            object(
                "{\"id\":\"check\",\"version\":1,\"title\":\"確認\","
                    + "\"paper\":{\"widthMm\":210,\"heightMm\":297,\"marginMm\":0},"
                    + "\"pagination\":{\"mode\":\"single\"},"
                    + "\"copies\":[{\"id\":\"a\",\"label\":\"納品書\"},{\"id\":\"b\",\"label\":\"受領書\"}],"
                    + "\"body\":{\"type\":\"box\",\"children\":[]}}"));
    List<FormData> records = FormData.listFromJson("[{\"values\":{}},{\"values\":{}}]");
    List<RenderPage> pages = Paginator.paginate(definition, records, 0);
    results.check("複写式のページ数（2件×2部）", pages.size(), 4);
    results.check("2ページ目の部の名前", ValueResolver.resolve("$copy.label", pages.get(1).scope()), "受領書");
    results.check("3ページ目は2件目の1部目", ValueResolver.resolve("$copy.number", pages.get(2).scope()) + "/"
        + ValueResolver.resolve("$record.number", pages.get(2).scope()), "1/2");
  }
}
