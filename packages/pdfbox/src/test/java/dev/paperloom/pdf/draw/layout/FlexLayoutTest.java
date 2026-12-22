package dev.paperloom.pdf.draw.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.draw.canvas.Rect;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.text.Units;
import dev.paperloom.pdf.values.RenderScope;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * row の子の幅。幅（widthMm）も weight もない子は、CSS の flex: 0 1 auto と同じく中身の幅（max-content）にする。
 * 期待値は Chrome で paperloom.css の stack・row を組んだときの幅（mm）。
 */
class FlexLayoutTest {

  private static final double TOLERANCE_MM = 0.01;

  @ParameterizedTest(name = "{0}")
  @CsvSource(
      delimiter = '|',
      value = {
        // stack は、子の幅のうち最も広いもの。幅のない box（中身は位置を決めて置くので幅にならない）と空白は 0。
        "stack の子の最大の幅 | {\"type\":\"stack\",\"children\":[{\"type\":\"box\",\"widthMm\":30,\"heightMm\":5,\"children\":[]},"
            + "{\"type\":\"box\",\"heightMm\":5,\"children\":[]},{\"type\":\"spacer\",\"heightMm\":3},"
            + "{\"type\":\"image\",\"src\":\"a.png\",\"widthMm\":25,\"heightMm\":5}]} | 30",
        // row は、子の幅と間隔の和。weight の子も中身の幅で数える（Chrome は flex-basis 0 を中身の幅の計算に使わない）。
        "row の子の幅と間隔の和 | {\"type\":\"row\",\"gapMm\":2,\"children\":[{\"type\":\"box\",\"widthMm\":10,\"heightMm\":5,\"children\":[]},"
            + "{\"type\":\"stack\",\"weight\":1,\"children\":[{\"type\":\"box\",\"widthMm\":20,\"heightMm\":5,\"children\":[]}]},"
            + "{\"type\":\"spacer\",\"weight\":1}]} | 34",
        "入れ子の stack と row | {\"type\":\"stack\",\"children\":[{\"type\":\"row\",\"gapMm\":1,\"children\":["
            + "{\"type\":\"box\",\"widthMm\":10,\"heightMm\":5,\"children\":[]},{\"type\":\"box\",\"widthMm\":15,\"heightMm\":5,\"children\":[]}]},"
            + "{\"type\":\"box\",\"widthMm\":20,\"heightMm\":5,\"children\":[]}]} | 26",
        "表示しない子は数えない | {\"type\":\"stack\",\"children\":[{\"type\":\"box\",\"widthMm\":10,\"heightMm\":5,\"children\":[]},"
            + "{\"type\":\"box\",\"widthMm\":50,\"heightMm\":5,\"children\":[],\"when\":{\"field\":\"code\",\"isEmpty\":false}}]} | 10",
        "幅のない box | {\"type\":\"box\",\"heightMm\":5,\"children\":[{\"type\":\"rect\",\"xMm\":0,\"yMm\":0,\"widthMm\":30,\"heightMm\":5}]} | 0",
        // 区切り線（SVG）は、幅を決めないと置き換え要素の既定の幅 300px になる。
        "区切り線のある stack | {\"type\":\"stack\",\"children\":[{\"type\":\"rule\"}]} | 79.375",
      })
  void 幅も_weight_もない子は中身の幅にする(String name, String child, double expectedMm) {
    String row = "{\"type\":\"row\",\"gapMm\":0,\"children\":[" + child + "]}";
    List<FlexLayout.Placed> placed = FlexLayout.row(Json.parseObject(row), new Rect(0, 0, 180, 20), context());
    assertEquals(expectedMm, placed.get(0).rect().width(), TOLERANCE_MM);
  }

  @Test
  void 表のある_stack_は中身の幅を_Chrome_の表の上限にする() {
    // 表（width: 100%・table-layout: fixed）の中身の幅を、Chrome は表の幅の上限（1,000,000px）として数える。
    // row の中で幅を決めない stack に表を置くと、横に並ぶ子はほとんど縮む。
    String stack =
        "{\"type\":\"stack\",\"children\":[{\"type\":\"table\",\"source\":\"lines\","
            + "\"columns\":[{\"header\":\"品名\",\"field\":\"name\",\"weight\":1}]}]}";
    assertEquals(
        Units.pxToMm(1_000_000), MaxContentWidth.of(Json.parseObject(stack), context()), TOLERANCE_MM);
  }

  private static DrawContext context() {
    RenderScope scope =
        new RenderScope(Map.of(), Map.of("lines", List.of()), Map.of(), new RenderScope.RecordPosition(1, 1), null, null);
    return new DrawContext(null, null, null, scope, Map.of(), "gothic", 0, 0);
  }
}
