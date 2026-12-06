package dev.paperloom.pdf.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.json.Json;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 帳票定義の検証。core（zod）と同じ定義を受け付ける。 */
class DefinitionValidationTest {

  @ParameterizedTest
  @ValueSource(strings = {"logo.png", "logo.PNG", "images/photo.JpEg", "a.WEBP", "b.Svg"})
  void 画像の拡張子の大文字と小文字を区別しない(String src) {
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":100,"heightMm":50,"marginMm":5},"pagination":{"mode":"single"},"inputs":{},
         "body":{"type":"box","children":[
           {"type":"image","src":"%s","xMm":0,"yMm":0,"widthMm":20,"heightMm":20}]}}
        """
            .formatted(src);
    List<String> codes =
        PaperloomValidator.validateDefinition(Json.parseObject(definition)).stream().map(Issue::code).toList();
    assertEquals(List.of(), codes);
  }

  @ParameterizedTest
  @ValueSource(strings = {"10000", "10001", "2147483648"})
  void 一覧の行の数の上限は_10000_行まで書ける(String maxRows) {
    // int に収まらない上限を読むと負の数になり、どの行の数も上限を超えたことになっていた。
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":210,"heightMm":297,"marginMm":10},"pagination":{"mode":"flow"},
         "inputs":{"lists":{"lines":{"fields":{"name":{"type":"string"}},"maxRows":%s}}},
         "body":{"type":"stack","children":[]}}
        """
            .formatted(maxRows);
    List<String> issues =
        PaperloomValidator.validateDefinition(Json.parseObject(definition)).stream()
            .map(issue -> issue.code() + " " + issue.path())
            .toList();
    assertEquals(
        "10000".equals(maxRows) ? List.of() : List.of("schema.invalid /inputs/lists/lines/maxRows"), issues);
  }

  @ParameterizedTest
  @ValueSource(strings = {"table", "fixedTable"})
  void 行の書式の条件は一覧の項目だけを参照できる(String type) {
    String table =
        "table".equals(type)
            ? """
              {"type":"table","source":"lines","columns":[{"header":"品名","field":"name","weight":1}],"rowStyles":%s}"""
            : """
              {"type":"fixedTable","source":"lines","xMm":0,"yMm":0,"rowHeightMm":8,
               "columns":[{"header":"品名","field":"name","widthMm":40}],"rowStyles":%s}""";
    String rowStyles =
        """
        [{"when":{"field":"amount","greaterThan":0},"fill":"#fff3c4","bold":true},
         {"when":{"any":[{"field":"missing","equals":1}]},"color":"#c62828"},
         {"when":{"field":"$page.number","equals":1},"bold":true},
         {"when":{"field":"name"},"bold":true}]""";
    String body =
        "table".equals(type)
            ? "{\"type\":\"stack\",\"children\":[" + table.formatted(rowStyles) + "]}"
            : "{\"type\":\"box\",\"children\":[" + table.formatted(rowStyles) + "]}";
    String pagination =
        "table".equals(type) ? "{\"mode\":\"flow\"}" : "{\"mode\":\"fixedRows\",\"list\":\"lines\",\"rowsPerPage\":5}";
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":210,"heightMm":297,"marginMm":10},"pagination":%s,
         "inputs":{"lists":{"lines":{"fields":{"name":{"type":"string"},"amount":{"type":"number"}}}}},
         "body":%s}
        """
            .formatted(pagination, body);
    List<String> issues =
        PaperloomValidator.validateDefinition(Json.parseObject(definition)).stream()
            .map(issue -> issue.code() + " " + issue.path())
            .toList();
    assertEquals(
        List.of(
            "reference.unknown_list_field /body/children/0/rowStyles/1/when/any/0/field",
            "reference.invalid_syntax /body/children/0/rowStyles/2/when/field",
            "schema.exactly_one_of /body/children/0/rowStyles/3/when"),
        issues);
  }

  /** table か fixedTable の1つの表を置いた帳票定義の検証結果（core の lower-cells.test.ts と同じ定義）。 */
  private static List<String> tableIssues(String type, String columns) {
    String table =
        "table".equals(type)
            ? "{\"type\":\"table\",\"source\":\"lines\",\"columns\":" + columns + "}"
            : "{\"type\":\"fixedTable\",\"source\":\"lines\",\"xMm\":0,\"yMm\":10,\"rowHeightMm\":8,\"columns\":" + columns + "}";
    String body =
        "table".equals(type)
            ? "{\"type\":\"stack\",\"children\":[" + table + "]}"
            : "{\"type\":\"box\",\"children\":[" + table + "]}";
    String pagination =
        "table".equals(type) ? "{\"mode\":\"flow\"}" : "{\"mode\":\"fixedRows\",\"list\":\"lines\",\"rowsPerPage\":5}";
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":210,"heightMm":297,"marginMm":10},"pagination":%s,
         "inputs":{"lists":{"lines":{"fields":{"name":{"type":"string"},"amount":{"type":"number"}}}}},
         "body":%s}
        """
            .formatted(pagination, body);
    return PaperloomValidator.validateDefinition(Json.parseObject(definition)).stream()
        .map(issue -> issue.code() + " " + issue.path())
        .toList();
  }

  @ParameterizedTest
  @ValueSource(strings = {"table", "fixedTable"})
  void 下段の参照の誤りを下段の場所で知らせる(String type) {
    String width = "table".equals(type) ? "\"weight\":1" : "\"widthMm\":40";
    String columns =
        """
        [{"header":"品名","field":"name",%1$s,"lower":{"header":"$text.missing","field":"missing"}},
         {"header":"金額","field":"amount",%1$s,"lower":{"header":"金額","field":"$page.number"}}]"""
            .formatted(width);
    assertEquals(
        List.of(
            "reference.unknown_list_field /body/children/0/columns/0/lower/field",
            "reference.invalid_syntax /body/children/0/columns/1/lower/field",
            "reference.unknown_text /body/children/0/columns/0/lower/header"),
        tableIssues(type, columns));
  }

  @ParameterizedTest
  @ValueSource(strings = {"table", "fixedTable"})
  void 下段の書式の名前と値の型を確かめる(String type) {
    String width = "table".equals(type) ? "\"weight\":1" : "\"widthMm\":40";
    String columns =
        """
        [{"header":"品名","field":"name",%1$s,"lower":{"header":"品名","field":"name","format":"yen"}},
         {"header":"金額","field":"amount",%1$s,
          "lower":{"header":"金額","field":"amount","format":{"type":"date","pattern":"M/d"}}}]"""
            .formatted(width);
    assertEquals(
        List.of(
            "reference.unknown_format /body/children/0/columns/0/lower/format",
            "reference.format_type_mismatch /body/children/0/columns/1/lower/format"),
        tableIssues(type, columns));
  }

  @ParameterizedTest
  @ValueSource(strings = {"table", "fixedTable"})
  void 下段には幅とバーコードを書けない(String type) {
    String width = "table".equals(type) ? "\"weight\":1" : "\"widthMm\":40";
    String columns =
        """
        [{"header":"品名","field":"name",%s,"lower":{"header":"品名","field":"name","barcode":{"symbology":"code128"}}}]"""
            .formatted(width);
    assertEquals(List.of("schema.invalid /body/children/0/columns/0/lower"), tableIssues(type, columns));
  }

  @org.junit.jupiter.api.Test
  void 明細の行の条件と最終ページの参照を確かめる() {
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":210,"heightMm":148,"marginMm":10},
         "pagination":{"mode":"fixedRows","list":"lines","rowsPerPage":5},
         "inputs":{"lists":{"lines":{"fields":{"kind":{"type":"string"},"amount":{"type":"number"}},
           "detailWhen":{"all":[{"field":"kind","equals":"detail"},{"field":"missing","isEmpty":false}]}}}},
         "body":{"type":"box","children":[
           {"type":"fixedTable","source":"lines","xMm":0,"yMm":0,"rowHeightMm":8,
            "columns":[{"header":"種類","field":"kind","widthMm":40,"hideRepeated":true}]},
           {"type":"text","field":"$page.isLast","format":{"type":"date","pattern":"yyyy"},
            "when":{"field":"$page.isLast","equals":true},"xMm":0,"yMm":60,"widthMm":40,"heightMm":6}]}}
        """;
    List<String> issues =
        PaperloomValidator.validateDefinition(Json.parseObject(definition)).stream()
            .map(issue -> issue.code() + " " + issue.path())
            .toList();
    assertEquals(List.of("reference.unknown_list_field /inputs/lists/lines/detailWhen/all/1/field"), issues);
  }

  @org.junit.jupiter.api.Test
  void 最終ページの参照は流し込みの帳票では使えない() {
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":210,"heightMm":297,"marginMm":10},"pagination":{"mode":"flow"},"inputs":{},
         "body":{"type":"stack","children":[{"type":"text","text":"x","when":{"field":"$page.isLast","equals":true}}]}}
        """;
    List<String> issues =
        PaperloomValidator.validateDefinition(Json.parseObject(definition)).stream()
            .map(issue -> issue.code() + " " + issue.path())
            .toList();
    assertEquals(List.of("reference.page_value_not_available /body/children/0/when/field"), issues);
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource(
      delimiter = '|',
      value = {
        "\"field\":\"photo\"|",
        "\"field\":\"photo\",\"src\":\"a.png\"|schema.exactly_one_of /body/children/0",
        "\"alt\":\"x\"|schema.exactly_one_of /body/children/0",
        "\"field\":\"missing\"|reference.unknown_field /body/children/0/field",
        "\"field\":\"$text.logo\"|reference.invalid_syntax /body/children/0/field"
      })
  void 画像はsrcかfieldのどちらか1つで_fieldはvaluesの項目だけ(String source, String expected) {
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":100,"heightMm":50,"marginMm":5},"pagination":{"mode":"single"},
         "inputs":{"values":{"photo":{"type":"string"}}},"texts":{"logo":"images/logo.png"},
         "body":{"type":"box","children":[{"type":"image",%s,"xMm":0,"yMm":0,"widthMm":20,"heightMm":20}]}}
        """
            .formatted(source);
    List<String> issues =
        PaperloomValidator.validateDefinition(Json.parseObject(definition)).stream()
            .map(issue -> issue.code() + " " + issue.path())
            .toList();
    assertEquals(expected == null ? List.of() : List.of(expected), issues);
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource(
      delimiter = '|',
      value = {"code128|", "qrcode|", "japanpost|layout.module_not_supported /body/children/0/moduleMm"})
  void moduleMmはカスタマバーコードに使えない(String symbology, String expected) {
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":100,"heightMm":50,"marginMm":5},"pagination":{"mode":"single"},"inputs":{},
         "body":{"type":"box","children":[
           {"type":"barcode","symbology":"%s","text":"1050011-3-2-1","moduleMm":0.5,"xMm":0,"yMm":0,"widthMm":80,"heightMm":20}]}}
        """
            .formatted(symbology);
    List<String> issues =
        PaperloomValidator.validateDefinition(Json.parseObject(definition)).stream()
            .map(issue -> issue.code() + " " + issue.path())
            .toList();
    assertEquals(expected == null ? List.of() : List.of(expected), issues);
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource(
      delimiter = '|',
      value = {
        "\"type\":\"string\",\"maxLength\":5|",
        "\"type\":\"number\",\"min\":0,\"max\":9|",
        "\"type\":\"number\",\"maxLength\":5|schema.invalid /inputs/values/a",
        "\"type\":\"date\",\"max\":5|schema.invalid /inputs/values/a"
      })
  void 上限下限は型に合うものだけ書ける(String spec, String expected) {
    String definition =
        """
        {"formatVersion":1,"id":"t","version":1,"title":"t",
         "paper":{"widthMm":100,"heightMm":50,"marginMm":5},"pagination":{"mode":"single"},
         "inputs":{"values":{"a":{%s}}},"body":{"type":"box","children":[]}}
        """
            .formatted(spec);
    List<String> issues =
        PaperloomValidator.validateDefinition(Json.parseObject(definition)).stream()
            .map(issue -> issue.code() + " " + issue.path())
            .distinct()
            .toList();
    assertEquals(expected == null ? List.of() : List.of(expected), issues);
  }
}

