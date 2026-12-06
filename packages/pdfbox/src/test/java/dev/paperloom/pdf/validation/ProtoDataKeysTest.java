package dev.paperloom.pdf.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.definition.FormDefinition;
import dev.paperloom.pdf.json.Json;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 印字データのキー __proto__。Java は他のキーと同じに扱い、inputs に書けない名前のキー（1abc）と同じ結果にする
 * （core の proto-data-keys.test.ts と同じ入力と期待値）。
 */
class ProtoDataKeysTest {

  private static final FormDefinition DEFINITION =
      new FormDefinition(
          Json.parseObject(
              """
              {"formatVersion":1,"id":"testFlow","version":1,"title":"テスト一覧",
               "paper":{"widthMm":210,"heightMm":297,"marginMm":12},
               "pagination":{"mode":"flow","pageNumber":{"position":"bottom-right"}},
               "inputs":{"values":{"title":{"type":"string"}},
                         "lists":{"lines":{"fields":{"name":{"type":"string"},"amount":{"type":"number"}}}}},
               "body":{"type":"stack","gapMm":2,"children":[
                 {"type":"text","field":"title","fontPt":16},
                 {"type":"table","source":"lines","columns":[
                   {"header":"品名","field":"name","weight":3},
                   {"header":"金額","field":"amount","weight":1,"format":{"type":"number"}}]},
                 {"type":"text","field":"$list.lines.sum.amount"}]}}
              """));

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"values\":{\"title\":\"A\",\"1abc\":\"x\"}} | data.unknown_field /values/1abc",
        "{\"lists\":{\"1abc\":[]}} | data.unknown_list /lists/1abc",
        "{\"lists\":{\"lines\":[{\"name\":\"A\",\"1abc\":1}]}} | data.unknown_field /lists/lines/0/1abc",
        "{\"values\":{\"1abc\":{\"a\":1}}} | data.invalid /values/1abc",
        "{\"lists\":{\"1abc\":\"x\"}} | data.invalid /lists/1abc",
        "{\"lists\":{\"lines\":[{\"1abc\":[1]}]}} | data.invalid /lists/lines/0/1abc",
      })
  void __proto__は_1abc_と同じ結果になる(String json, String expected) {
    assertEquals(List.of(expected), summary(json));
    assertEquals(List.of(expected.replace("1abc", "__proto__")), summary(json.replace("1abc", "__proto__")));
  }

  @Test
  void 仕様にない一覧___proto___の行も値の形を確かめる() {
    assertEquals(
        List.of("data.invalid /lists/__proto__/0/__proto__"),
        summary("{\"lists\":{\"__proto__\":[{\"__proto__\":{\"a\":1}}]}}"));
  }

  private static List<String> summary(String json) {
    return PaperloomValidator.validateRecordsJson(DEFINITION, Json.parse(json)).stream()
        .map(issue -> issue.code() + " " + issue.path())
        .toList();
  }
}
