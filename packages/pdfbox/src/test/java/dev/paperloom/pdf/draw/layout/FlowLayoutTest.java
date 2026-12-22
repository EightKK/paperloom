package dev.paperloom.pdf.draw.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.paperloom.pdf.draw.DrawContext;
import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.text.LineMetrics;
import dev.paperloom.pdf.values.RenderScope;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** flow の帳票の本体のページ分け。画面（@paperloom/vue）と同じ幅で組む。 */
class FlowLayoutTest {

  private static final double CONTENT_WIDTH_MM = 190;

  @Test
  void 本体の_stack_の幅の指定を子の幅に使う() {
    // 画面では本体の stack も widthMm の幅になり、その中で子を組む（折り返しやページ数が変わる）。
    List<List<FlowLayout.Item>> pages =
        FlowLayout.paginate(
            Json.parseObject(
                "{\"type\":\"stack\",\"widthMm\":20,\"children\":[{\"type\":\"rect\",\"heightMm\":10}]}"),
            px(CONTENT_WIDTH_MM),
            px(277),
            context());
    FlowLayout.Block block = (FlowLayout.Block) pages.get(0).get(0);
    assertEquals(px(20), block.widthPx());
  }

  @Test
  void 本体の_stack_に幅の指定がなければ描ける領域の幅にする() {
    List<List<FlowLayout.Item>> pages =
        FlowLayout.paginate(
            Json.parseObject("{\"type\":\"stack\",\"children\":[{\"type\":\"rect\",\"heightMm\":10}]}"),
            px(CONTENT_WIDTH_MM),
            px(277),
            context());
    FlowLayout.Block block = (FlowLayout.Block) pages.get(0).get(0);
    assertEquals(px(CONTENT_WIDTH_MM), block.widthPx());
  }

  // ---- 用紙より長い空白・高い部品（期待値は Chrome で印刷したときのページ数と位置） ----

  /** 100mm 四方・余白 10mm の用紙の、描ける領域の高さ。 */
  private static final double PAGE_HEIGHT_MM = 80;

  /** 位置の比べ方の許し（px）。長さを 1/64 px に切り捨てて足すので、1px 未満の差は出る。 */
  private static final double POSITION_TOLERANCE_PX = 1;

  @Test
  void 用紙より長い空白は_残りを何ページ先へでも繰り越す() {
    List<List<FlowLayout.Item>> pages =
        paginateSmallPaper(
            "[{\"type\":\"rect\",\"heightMm\":5},{\"type\":\"spacer\",\"heightMm\":300},{\"type\":\"rect\",\"heightMm\":5}]");
    // 5 + 300 = 305mm は 80mm のページの4ページ目の 65mm の位置で終わり、続きの部品はそこから描く。
    assertEquals(4, pages.size());
    FlowLayout.Block last = (FlowLayout.Block) pages.get(3).get(0);
    assertEquals(px(65), last.yPx(), POSITION_TOLERANCE_PX);
  }

  @Test
  void 用紙より高い部品は_ページの境で切って続きを次のページに描く() {
    List<List<FlowLayout.Item>> pages =
        paginateSmallPaper(
            "[{\"type\":\"image\",\"src\":\"figure.svg\",\"widthMm\":60,\"heightMm\":300},{\"type\":\"rect\",\"heightMm\":5}]");
    assertEquals(4, pages.size());
    for (int page = 0; page < 4; page++) {
      FlowLayout.Block slice = (FlowLayout.Block) pages.get(page).get(0);
      assertEquals("image", slice.component().string("type"));
      assertEquals(-page * px(PAGE_HEIGHT_MM), slice.yPx(), POSITION_TOLERANCE_PX);
    }
    FlowLayout.Block last = (FlowLayout.Block) pages.get(3).get(1);
    assertEquals(px(60), last.yPx(), POSITION_TOLERANCE_PX);
  }

  @Test
  void ページの途中で入らない高い部品は_次のページの先頭から描く() {
    List<List<FlowLayout.Item>> pages =
        paginateSmallPaper(
            "[{\"type\":\"rect\",\"heightMm\":5},{\"type\":\"image\",\"src\":\"figure.svg\",\"widthMm\":60,\"heightMm\":300},"
                + "{\"type\":\"rect\",\"heightMm\":5}]");
    assertEquals(5, pages.size());
    assertEquals(0, ((FlowLayout.Block) pages.get(1).get(0)).yPx(), POSITION_TOLERANCE_PX);
    FlowLayout.Block last = (FlowLayout.Block) pages.get(4).get(1);
    assertEquals(px(60), last.yPx(), POSITION_TOLERANCE_PX);
  }

  @ParameterizedTest
  @ValueSource(doubles = {-37.8, 0})
  @Timeout(10)
  void 描ける領域の高さがなくてもページ分けを終える(double pageHeightPx) {
    // 余白が用紙の高さの半分以上ある定義（検証では layout.out_of_bounds）を、検証を止めて描いたとき。
    // ページの高さが 0 以下だと、部品を送る先のページがいつまでも足りず、ページを作り続けてメモリを使い果たしていた。
    List<List<FlowLayout.Item>> pages =
        FlowLayout.paginate(
            Json.parseObject(
                "{\"type\":\"stack\",\"gapMm\":0,\"children\":[{\"type\":\"rect\",\"heightMm\":1},"
                    + "{\"type\":\"spacer\",\"heightMm\":1},{\"type\":\"rect\",\"heightMm\":1}]}"),
            px(80),
            pageHeightPx,
            context());
    // 1px のページとして分ける（1mm は約 3.78px なので、部品1つが 4 ページにかかる）。
    assertEquals(true, pages.size() > 3 && pages.size() < 20, "ページ数 " + pages.size());
  }

  private static List<List<FlowLayout.Item>> paginateSmallPaper(String children) {
    return FlowLayout.paginate(
        Json.parseObject("{\"type\":\"stack\",\"gapMm\":0,\"children\":" + children + "}"),
        px(80),
        px(PAGE_HEIGHT_MM),
        context());
  }

  private static double px(double mm) {
    return LineMetrics.mmToLayoutUnit(mm);
  }

  private static DrawContext context() {
    RenderScope scope =
        new RenderScope(Map.of(), Map.of(), Map.of(), new RenderScope.RecordPosition(1, 1), null, null);
    return new DrawContext(null, null, null, scope, Map.of(), "gothic", 0, 0);
  }
}
