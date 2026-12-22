package dev.paperloom.pdf.svg;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * SVG を PDF のフォームにする。帳票の画像は外から差し替えられるデータなので、どんな SVG でも例外で帳票を止めず、
 * 描けるところまで描くか、上限を超えたものは読み込みの誤り（IllegalArgumentException）にする。
 */
class SvgRendererTest {

  private static final Duration LIMIT = Duration.ofSeconds(20);

  // ---- パスのデータの誤り：誤りの手前までを描く（SVG の仕様） ----

  @Test
  void 座標が足りないパスは誤りの手前までを描く() throws IOException {
    String content = content(svg("<path d=\"M0 0 L10 10 L20 20 L\"/>"));
    assertTrue(content.contains("10 10 l"), content);
    assertTrue(content.contains("20 20 l"), content);
  }

  @Test
  void 数として読めない値で始まる移動は描かない() throws IOException {
    String content = content(svg("<path d=\"M1e 2 L10 10\"/><rect width=\"5\" height=\"5\"/>"));
    assertFalse(content.contains("10 10 l"), content);
    assertTrue(content.contains("5 5 l"), content);
  }

  @Test
  void 旗が途中で終わる弧は手前までを描く() throws IOException {
    String content = content(svg("<path d=\"M0 0 L5 5 A10 10 0 0\"/>"));
    assertTrue(content.contains("5 5 l"), content);
  }

  @Test
  void 旗が0か1でない弧は手前までを描く() throws IOException {
    String content = content(svg("<path d=\"M0 0 L5 5 A10 10 0 2 1 20 20\"/>"));
    assertTrue(content.contains("5 5 l"), content);
    assertFalse(content.contains("20 20"), content);
  }

  @Test
  void 極めて小さい弧は直線にして続きも描く() throws IOException {
    String content = content(svg("<path d=\"M0 0 a10 10 0 0 1 1e-200 0 L5 5\"/>"));
    assertTrue(content.contains("5 5 l"), content);
  }

  @Test
  void 範囲を超える数は誤りとして手前までを描く() throws IOException {
    String content = content(svg("<path d=\"M0 0 L5 5 L1e999 0 L7 7\"/>"));
    assertTrue(content.contains("5 5 l"), content);
    assertFalse(content.contains("7 7 l"), content);
    assertFalse(content.contains("Infinity"), content);
  }

  @Test
  void 単精度に収まらない座標は書かない() throws IOException {
    String content = content(svg("<path d=\"M0 0 L5 5 l3e38 0 l3e38 0 L7 7\"/>"));
    assertTrue(content.contains("5 5 l"), content);
    assertFalse(content.contains("Infinity"), content);
  }

  @Test
  void 区切りを省いた数の並びも読む() throws IOException {
    // -.5.5 は -0.5 と 0.5、1e-3-2.5 は 0.001 と -2.5（SVG のパスの文法）。
    String content = content(svg("<path d=\"M-.5.5l1e-3-2.5.5.5zm1 1h2v2\" stroke=\"black\"/>"));
    assertTrue(content.contains("-0.5 0.5 m"), content);
    assertTrue(content.contains("-0.499 -2 l"), content);
    assertTrue(content.contains("2.5 1.5 l"), content);
  }

  @Test
  void 範囲を超える大きさの図形は描かない() throws IOException {
    String content = content(svg("<rect width=\"1e999\" height=\"5\"/><rect width=\"7\" height=\"7\"/>"));
    assertFalse(content.contains("Infinity"), content);
    assertTrue(content.contains("7 7 l"), content);
  }

  @Test
  void 長さがすべて0の破線は実線にする() throws IOException {
    // PDF では長さがすべて 0 の破線は誤り（表示や印刷の側で失敗する）。SVG では実線として描く。
    String content = content(svg("<line x2=\"10\" stroke=\"black\" stroke-dasharray=\"0 0\"/>"));
    assertTrue(content.contains("10 0 l"), content);
    assertFalse(content.contains(" d\n"), content);
  }

  // ---- 色 ----

  @Test
  void 空白を含む_rgb_を読む() throws IOException {
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" fill=\"rgb( 255, 0, 0 )\"/>")).contains("1 0 0 rg"));
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" fill=\"rgb(0 255 0)\"/>")).contains("0 1 0 rg"));
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" fill=\"rgba(0,0,255,1)\"/>")).contains("0 0 1 rg"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"rgb", "rgb(a,b,c)", "rgb(1,2)", "#12345", "#1234567", "#ggg", "hsl(10, 20, 30)", "notacolor"})
  void 読めない色は指定がないものとして扱う(String color) throws IOException {
    // 塗りの初期値（黒）で塗る。読めない色を「塗らない」にすると、ブラウザで見える図形が消える。
    String content = content(svg("<rect width=\"5\" height=\"5\" fill=\"" + color + "\"/>"));
    assertTrue(content.contains("0 0 0 rg"), content);
  }

  @Test
  void 読めない色は親の色を引き継ぐ() throws IOException {
    String content = content(svg("<g fill=\"#0000ff\"><rect width=\"5\" height=\"5\" fill=\"rgb(x)\"/></g>"));
    assertTrue(content.contains("0 0 1 rg"), content);
  }

  @Test
  void CSS_の色の名前をすべて読む() throws IOException {
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" fill=\"rebeccapurple\"/>")).contains("0.4 0.2 0.6 rg"));
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" fill=\"MediumSeaGreen\"/>")).contains("0.2353 0.702 0.4431 rg"));
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" fill=\"lightgoldenrodyellow\"/>")).contains("0.9804 0.9804 0.8235 rg"));
  }

  @Test
  void hsl_と_hsla_を読む() throws IOException {
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" fill=\"hsl(120, 100%, 50%)\"/>")).contains("0 1 0 rg"));
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" fill=\"hsl(0.5turn 100% 25%)\"/>")).contains("0 0.5 0.5 rg"));
    PDFormXObject form = form(svg("<rect width=\"5\" height=\"5\" fill=\"hsla(240, 100%, 50%, 0.5)\"/>"));
    assertTrue(text(form).contains("0 0 1 rg"), text(form));
    assertEquals(List.of(0.5f), fillAlphas(form));
  }

  @Test
  void 色の不透明度を塗りの不透明度に掛ける() throws IOException {
    assertEquals(List.of(0x88 / 255f), fillAlphas(form(svg("<rect width=\"5\" height=\"5\" fill=\"#f008\"/>"))));
    assertEquals(
        List.of(0x80 / 255f * 0.5f),
        fillAlphas(form(svg("<rect width=\"5\" height=\"5\" fill=\"#ff000080\" fill-opacity=\"0.5\"/>"))));
    assertEquals(List.of(0.25f), fillAlphas(form(svg("<rect width=\"5\" height=\"5\" fill=\"rgb(0 0 0 / 25%)\"/>"))));
  }

  // ---- 切り抜き ----

  /** 80×80 の赤い四角を clipPath で切り抜いた絵の、切り抜いた内側か（10 刻みの升目の中央の色で確かめる）。 */
  private static boolean[] clipped(String clipPath, int... points) throws IOException {
    BufferedImage image = image(clipPath + "<rect width=\"80\" height=\"80\" fill=\"red\" clip-path=\"url(#c)\"/>");
    boolean[] inside = new boolean[points.length / 2];
    for (int index = 0; index < inside.length; index++) {
      inside[index] = (image.getRGB(points[2 * index], points[2 * index + 1]) & 0xFFFFFF) == 0xFF0000;
    }
    return inside;
  }

  @Test
  void clipPath_の中の_use_をたどる() throws IOException {
    String clip = "<defs><rect id=\"r\" width=\"20\" height=\"20\"/><clipPath id=\"c\"><use href=\"#r\" x=\"10\"/></clipPath></defs>";
    assertArrayEquals(new boolean[] {false, true, false}, clipped(clip, 5, 5, 15, 15, 50, 50));
  }

  @Test
  void clipPath_の規則と変換を使う() throws IOException {
    String ring = "<path d=\"M0 0H80V80H0ZM20 20H60V60H20Z\"";
    assertArrayEquals(new boolean[] {true, false}, clipped("<clipPath id=\"c\">" + ring + " clip-rule=\"evenodd\"/></clipPath>", 10, 10, 40, 40));
    // ほかの図形とまとめても、穴は残る。
    String two = "<clipPath id=\"c\">" + ring + " clip-rule=\"evenodd\"/><circle cx=\"40\" cy=\"40\" r=\"8\"/></clipPath>";
    assertArrayEquals(new boolean[] {true, false, true}, clipped(two, 10, 10, 25, 25, 40, 40));
    String moved = "<clipPath id=\"c\" transform=\"translate(30 30)\"><rect width=\"20\" height=\"20\"/></clipPath>";
    assertArrayEquals(new boolean[] {false, true}, clipped(moved, 10, 10, 40, 40));
    String box = "<clipPath id=\"c\" clipPathUnits=\"objectBoundingBox\"><rect width=\".5\" height=\"50%\"/></clipPath>";
    assertArrayEquals(new boolean[] {true, true, false}, clipped(box, 10, 10, 35, 35, 45, 45));
  }

  @Test
  void clipPath_の中の向きの違う図形の重なりに穴を空けない() throws IOException {
    String clip = "<clipPath id=\"c\"><rect width=\"40\" height=\"40\"/><path d=\"M20 20V60H60V20Z\"/></clipPath>";
    assertArrayEquals(new boolean[] {true, true, true, false}, clipped(clip, 10, 10, 30, 30, 50, 50, 70, 70));
  }

  @Test
  void 図形のない_clipPath_は何も描かず参照先のない指定は切り抜かない() throws IOException {
    assertArrayEquals(new boolean[] {false}, clipped("<clipPath id=\"c\"/>", 40, 40));
    assertArrayEquals(new boolean[] {false}, clipped("<clipPath id=\"c\"><rect display=\"none\" width=\"80\" height=\"80\"/></clipPath>", 40, 40));
    assertArrayEquals(new boolean[] {true}, clipped("", 40, 40));
  }

  // ---- 入れ子の svg・symbol・画像の枠 ----

  /** 絵の点の色（赤・緑・青の 16 進）。 */
  private static String color(BufferedImage image, int x, int y) {
    return String.format("%06x", image.getRGB(x, y) & 0xFFFFFF);
  }

  @Test
  void 入れ子の_svg_と_symbol_は縦横の比を保つ() throws IOException {
    String circle = " viewBox=\"0 0 10 10\"><rect width=\"10\" height=\"10\" fill=\"red\"/>";
    BufferedImage nested = image("<svg x=\"10\" y=\"10\" width=\"60\" height=\"20\"" + circle + "</svg>");
    assertEquals("ffffff ff0000 ffffff", color(nested, 15, 20) + " " + color(nested, 40, 20) + " " + color(nested, 65, 20));
    BufferedImage symbol =
        image("<symbol id=\"s\" preserveAspectRatio=\"xMaxYMid\"" + circle + "</symbol><use href=\"#s\" width=\"60\" height=\"20\"/>");
    assertEquals("ffffff ff0000", color(symbol, 30, 10) + " " + color(symbol, 50, 10));
    BufferedImage stretched = image("<svg width=\"60\" height=\"20\" preserveAspectRatio=\"none\"" + circle + "</svg>");
    assertEquals("ff0000 ff0000", color(stretched, 5, 10) + " " + color(stretched, 55, 10));
  }

  @Test
  void 入れ子の_svg_の枠からはみ出した中身を切る() throws IOException {
    String body = "><rect width=\"90\" height=\"90\" fill=\"red\"/></svg>";
    BufferedImage hidden = image("<svg x=\"10\" y=\"10\" width=\"30\" height=\"30\"" + body);
    assertEquals("ff0000 ffffff", color(hidden, 20, 20) + " " + color(hidden, 50, 50));
    BufferedImage visible = image("<svg x=\"10\" y=\"10\" width=\"30\" height=\"30\" overflow=\"visible\"" + body);
    assertEquals("ff0000", color(visible, 50, 50));
  }

  @Test
  void 埋め込みの画像を_preserveAspectRatio_に従って置く() throws IOException {
    String image = "<image href=\"data:image/png;base64," + png(10, 10) + "\" x=\"10\" y=\"10\" width=\"60\" height=\"20\"";
    BufferedImage left = image(image + " preserveAspectRatio=\"xMinYMid\"/>");
    assertEquals("000000 ffffff", color(left, 15, 20) + " " + color(left, 40, 20));
    BufferedImage slice = image(image + " preserveAspectRatio=\"xMidYMid slice\"/>");
    assertEquals("000000 000000 ffffff", color(slice, 15, 20) + " " + color(slice, 65, 20) + " " + color(slice, 40, 40));
  }

  // ---- グラデーションの基準の囲み ----

  @Test
  void 曲線の図形の囲みに制御点を含めない() {
    // 頂点は t = 0.5 で y = 0。制御点（y = -20）まで含めると、囲みに対する割合で決まる色の境がずれる。
    assertArrayEquals(new double[] {0, 0, 80, 60}, SvgPath.bounds(SvgPath.parse("M0 60 C0 -20 80 -20 80 60Z")), 1e-9);
    assertArrayEquals(new double[] {0, 0, 40, 10}, SvgPath.bounds(SvgPath.parse("M0 0 Q20 20 40 0")), 1e-9);
    assertArrayEquals(new double[] {10, 30, 60, 30}, SvgPath.bounds(SvgPath.parse("M10 60 A30 30 0 0 1 70 60Z")), 0.01);
  }

  // ---- グラデーションの線 ----

  @Test
  void グラデーションの線は輪郭で切り抜いて塗る() throws IOException {
    String gradient = "<defs><linearGradient id=\"g\"><stop stop-color=\"red\"/><stop offset=\"1\" stop-color=\"blue\"/></linearGradient></defs>";
    String content = content(svg(gradient + "<path d=\"M10 10H50V50\" fill=\"none\" stroke=\"url(#g)\" stroke-width=\"4\"/>"));
    assertTrue(content.contains("W\nn"), content);
    assertTrue(content.contains(" sh"), content);
    // 線の外側の角（太さの半分だけ外）を通る。
    assertTrue(content.contains("52 8 "), content);
  }

  @Test
  void 細かい破線のグラデーションの線は上限で止める() {
    String gradient = "<defs><linearGradient id=\"g\"><stop stop-color=\"red\"/></linearGradient></defs>";
    String line = "<path d=\"M0 0H1000000V9\" fill=\"none\" stroke=\"url(#g)\" stroke-dasharray=\"0.001\"/>";
    assertTimeoutPreemptively(LIMIT, () -> assertThrows(IllegalArgumentException.class, () -> form(svg(gradient + line))));
  }

  // ---- CSS・switch・代わりの色 ----

  @Test
  void CSS_の規則は書いた順より詳細度を優先する() throws IOException {
    String css = "<style>#a{fill:#010000} .b{fill:#ff0000} rect{fill:#0000ff}</style>";
    assertTrue(content(svg(css + "<rect class=\"b\" width=\"5\" height=\"5\"/>")).contains("1 0 0 rg"));
    assertTrue(content(svg(css + "<rect width=\"5\" height=\"5\"/>")).contains("0 0 1 rg"));
    assertTrue(content(svg(css + "<rect id=\"a\" class=\"b\" width=\"5\" height=\"5\"/>")).contains("0.0039 0 0 rg"));
    // 詳細度が同じなら、後に書いた規則を使う。
    String same = "<style>.a{fill:red}</style><style>.b{fill:lime}</style><rect class=\"b a\" width=\"5\" height=\"5\"/>";
    assertTrue(content(svg(same)).contains("0 1 0 rg"));
  }

  @Test
  void グラデーションの色の区切りに_CSS_の規則を使う() throws IOException {
    String svg =
        "<style>.s{stop-color:red}</style><linearGradient id=\"g\"><stop class=\"s\"/></linearGradient>"
            + "<rect width=\"80\" height=\"80\" fill=\"url(#g)\"/>";
    assertEquals("ff0000", color(image(svg), 40, 40));
  }

  @Test
  void switch_は条件に合う最初の候補だけを描く() throws IOException {
    String choices =
        "<switch><foreignObject width=\"9\" height=\"9\"/><rect systemLanguage=\"fr\" width=\"6\" height=\"6\"/>"
            + "<rect systemLanguage=\"en, ja-JP\" width=\"5\" height=\"5\"/><rect width=\"7\" height=\"7\"/></switch>";
    String content = content(svg(choices));
    assertTrue(content.contains("5 5 l"), content);
    assertFalse(content.contains("6 6 l") || content.contains("7 7 l"), content);
    String extension = "<switch><g requiredExtensions=\"http://example.com/x\"><rect width=\"6\" height=\"6\"/></g><rect width=\"7\" height=\"7\"/></switch>";
    assertFalse(content(svg(extension)).contains("6 6 l"));
    assertTrue(content(svg(extension)).contains("7 7 l"));
  }

  @Test
  void 参照先のない_url_は代わりの色で描く() throws IOException {
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" fill=\"url(#x) lime\"/>")).contains("0 1 0 rg"));
    assertTrue(content(svg("<rect width=\"5\" height=\"5\" stroke=\"url(#x) lime\"/>")).contains("0 1 0 RG"));
    assertFalse(content(svg("<rect width=\"5\" height=\"5\" fill=\"url(#x)\"/>")).contains("5 5 l"));
    assertFalse(content(svg("<rect width=\"5\" height=\"5\" fill=\"url(#x) none\"/>")).contains("5 5 l"));
  }

  // ---- 書き方の誤りで止めない ----

  @Test
  void 閉じかっこのない_url_も参照として読む() throws IOException {
    String content =
        content(
            svg(
                "<defs><linearGradient id=\"g\"><stop offset=\"0\" stop-color=\"red\"/><stop offset=\"1\" stop-color=\"blue\"/>"
                    + "</linearGradient></defs><rect width=\"5\" height=\"5\" fill=\"url(#g\"/>"));
    assertTrue(content.contains(" sh"), content);
  }

  @ParameterizedTest
  @ValueSource(strings = {"99999999999", "1e999", "-5", "heavy"})
  void 読めない太さの指定でも止めない(String weight) throws IOException {
    String content = content(svg("<rect width=\"5\" height=\"5\" font-weight=\"" + weight + "\"/>"));
    assertTrue(content.contains("5 5 l"), content);
  }

  @Test
  void 埋め込み画像の_base64_が壊れていても他を描く() throws IOException {
    String content =
        content(svg("<image href=\"data:image/png;base64,@@@=x=\" width=\"5\" height=\"5\"/><rect width=\"5\" height=\"5\"/>"));
    assertTrue(content.contains("5 5 l"), content);
  }

  @Test
  void use_で繰り返す埋め込み画像は1回だけ読み込む() throws IOException {
    String image = "<image id=\"i\" href=\"data:image/png;base64," + png(4, 3) + "\" width=\"4\" height=\"3\"/>";
    PDFormXObject form = form(svg("<defs>" + image + "</defs><use href=\"#i\"/><use href=\"#i\" x=\"5\"/><use href=\"#i\" x=\"10\"/>"));
    assertEquals(3, count(text(form), " Do"), text(form));
    assertEquals(1, count(form.getResources().getXObjectNames()));
  }

  @Test
  void 大きさが上限を超える埋め込み画像は描かない() throws IOException {
    String image = "<image href=\"data:image/png;base64," + png(16_385, 1) + "\" width=\"10\" height=\"1\"/>";
    String content = content(svg(image + "<rect width=\"5\" height=\"5\"/>"));
    assertFalse(content.contains(" Do"), content);
    assertTrue(content.contains("5 5 l"), content);
  }

  @Test
  void 範囲を超える_viewBox_は使わない() throws IOException {
    SvgRenderer renderer =
        SvgRenderer.parse(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 1e999 10\" width=\"40\" height=\"20\"><rect width=\"5\" height=\"5\"/></svg>"
                .getBytes(StandardCharsets.UTF_8),
            new PDDocument(),
            null);
    assertEquals(40, renderer.width());
    assertEquals(20, renderer.height());
    assertFalse(text(renderer.toForm()).contains("Infinity"));
  }

  @Test
  void 大きさが0の_viewBox_は描かない() throws IOException {
    String root = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 0 10\"><rect width=\"5\" height=\"5\"/></svg>";
    assertFalse(text(form(root)).contains("5 5 l"));
    String nested = svg("<svg viewBox=\"0 0 0 10\" width=\"10\" height=\"10\"><rect width=\"5\" height=\"5\"/></svg><rect width=\"7\" height=\"7\"/>");
    String content = content(nested);
    assertFalse(content.contains("5 5 l"), content);
    assertTrue(content.contains("7 7 l"), content);
    String symbol =
        svg("<symbol id=\"s\" viewBox=\"0 0 10 0\"><rect width=\"5\" height=\"5\"/></symbol><use href=\"#s\" width=\"10\" height=\"10\"/>");
    assertFalse(content(symbol).contains("5 5 l"));
  }

  // ---- 長さの % ----

  @Test
  void 百分率の長さは_viewBox_の大きさに対して決める() throws IOException {
    String content =
        content(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 200 100\">"
                + "<rect x=\"10%\" y=\"10%\" width=\"50%\" height=\"50%\"/></svg>");
    assertTrue(content.contains("20 10 m"), content);
    assertTrue(content.contains("120 60 l"), content);
  }

  @Test
  void 線の太さの百分率は対角線の長さに対して決める() throws IOException {
    // 対角線の長さは √((幅² + 高さ²) / 2)。300×400 なら √125000 ≒ 353.553（PDF には小数第4位まで書く）。
    String content =
        content(
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 300 400\">"
                + "<line x2=\"10\" y2=\"10\" stroke=\"black\" stroke-width=\"10%\"/></svg>");
    assertTrue(content.contains("35.3553 w"), content);
  }

  // ---- use の繰り返しと上限 ----

  @Test
  void 自分を参照する_use_は描かない() throws IOException {
    String content =
        assertTimeoutPreemptively(LIMIT, () -> content(svg("<g id=\"a\"><rect width=\"5\" height=\"5\"/><use href=\"#a\" x=\"10\"/></g>")));
    assertEquals(1, count(content, "5 5 l"), content);
  }

  @Test
  void 自分自身を参照する_use_は描かない() throws IOException {
    String content =
        assertTimeoutPreemptively(LIMIT, () -> content(svg("<use id=\"u\" href=\"#u\"/><rect width=\"5\" height=\"5\"/>")));
    assertEquals(1, count(content, "5 5 l"), content);
  }

  @Test
  void 互いに参照する_use_は描かない() throws IOException {
    String content =
        assertTimeoutPreemptively(
            LIMIT,
            () ->
                content(
                    svg(
                        "<defs><g id=\"a\"><rect width=\"5\" height=\"5\"/><use href=\"#b\"/></g>"
                            + "<g id=\"b\"><rect width=\"7\" height=\"7\"/><use href=\"#a\"/></g></defs><use href=\"#a\"/>")));
    assertEquals(1, count(content, "5 5 l"), content);
    assertEquals(1, count(content, "7 7 l"), content);
  }

  @Test
  void use_で増える量が上限を超える_SVG_は読み込みの誤りにする() {
    // 10 個ずつ 7 段に参照すると 1 千万個の図形になる（1KB ほどの SVG で、上限がなければ 1GB 近い PDF を作っていた）。
    StringBuilder defs = new StringBuilder("<defs><rect id=\"l0\" width=\"1\" height=\"1\"/>");
    for (int level = 1; level <= 7; level++) {
      defs.append("<g id=\"l").append(level).append("\">");
      for (int copy = 0; copy < 10; copy++) {
        defs.append("<use href=\"#l").append(level - 1).append("\"/>");
      }
      defs.append("</g>");
    }
    String bomb = svg(defs + "</defs><use href=\"#l7\"/>");
    assertTimeoutPreemptively(LIMIT, () -> assertThrows(IllegalArgumentException.class, () -> form(bomb)));
  }

  @Test
  void 同じ長いパスを何度も参照する_SVG_も上限で止める() {
    StringBuilder path = new StringBuilder("M0 0");
    for (int index = 0; index < 20_000; index++) {
      path.append(" L").append(index % 10).append(' ').append(index % 7);
    }
    StringBuilder uses = new StringBuilder();
    for (int index = 0; index < 500; index++) {
      uses.append("<use href=\"#p\"/>");
    }
    String svg = svg("<defs><path id=\"p\" d=\"" + path + "\"/></defs>" + uses);
    assertTimeoutPreemptively(LIMIT, () -> assertThrows(IllegalArgumentException.class, () -> form(svg)));
  }

  @Test
  void 入れ子が深すぎる_SVG_は読み込みの誤りにする() {
    String deep = svg("<g>".repeat(10_000) + "<rect width=\"5\" height=\"5\"/>" + "</g>".repeat(10_000));
    assertTimeoutPreemptively(LIMIT, () -> assertThrows(IllegalArgumentException.class, () -> form(deep)));
  }

  @Test
  void use_の連なりが深すぎる_SVG_は読み込みの誤りにする() {
    // 要素の入れ子は浅くても、use が次の use を参照し続けると、描くときの入れ子が深くなる。
    StringBuilder chain = new StringBuilder("<defs><rect id=\"u0\" width=\"5\" height=\"5\"/>");
    for (int index = 1; index <= 5_000; index++) {
      chain.append("<use id=\"u").append(index).append("\" href=\"#u").append(index - 1).append("\"/>");
    }
    String svg = svg(chain + "</defs><use href=\"#u5000\"/>");
    assertTimeoutPreemptively(LIMIT, () -> assertThrows(IllegalArgumentException.class, () -> form(svg)));
  }

  @Test
  void 閉じない注釈の多い_style_も時間をかけずに読む() {
    String svg = svg("<style>" + "/*a".repeat(100_000) + "</style><rect width=\"5\" height=\"5\"/>");
    assertTimeoutPreemptively(LIMIT, () -> assertTrue(content(svg).contains("5 5 l")));
  }

  @Test
  void 数字やかっこの多い指定も時間をかけずに読む() {
    // 正規表現の後戻りで、長さの2乗の時間（1万6千字で 3〜13 秒）がかかっていた。
    String weight = svg("<g font-weight=\"" + "1".repeat(200_000) + "x\"/><rect width=\"5\" height=\"5\"/>");
    assertTimeoutPreemptively(LIMIT, () -> assertTrue(content(weight).contains("5 5 l")));
    String transform = svg("<g transform=\"" + "scale(".repeat(100_000) + "\"/><rect width=\"5\" height=\"5\"/>");
    assertTimeoutPreemptively(LIMIT, () -> assertTrue(content(transform).contains("5 5 l")));
    String color = svg("<rect width=\"5\" height=\"5\" fill=\"rgb(" + "1".repeat(200_000) + "x,0,0)\"/>");
    assertTimeoutPreemptively(LIMIT, () -> assertTrue(content(color).contains("5 5 l")));
  }

  // ---- 道具 ----

  private static String svg(String body) {
    return "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" viewBox=\"0 0 100 100\">"
        + body
        + "</svg>";
  }

  private static PDFormXObject form(String svg) throws IOException {
    PDDocument document = new PDDocument();
    return SvgRenderer.parse(svg.getBytes(StandardCharsets.UTF_8), document, null).toForm();
  }

  /** SVG（viewBox は 100×100）を、1単位を1画素にして描いた絵。 */
  private static BufferedImage image(String body) throws IOException {
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(new PDRectangle(100, 100));
      document.addPage(page);
      try (PDPageContentStream content = new PDPageContentStream(document, page)) {
        content.drawForm(SvgRenderer.parse(svg(body).getBytes(StandardCharsets.UTF_8), document, null).toForm());
      }
      return new PDFRenderer(document).renderImage(0);
    }
  }

  private static String content(String svg) throws IOException {
    return text(form(svg));
  }

  private static String text(PDFormXObject form) throws IOException {
    try (InputStream input = form.getContentStream().createInputStream()) {
      return new String(input.readAllBytes(), StandardCharsets.ISO_8859_1);
    }
  }

  /** フォームの中で使った塗りの不透明度（ExtGState の ca）。 */
  private static List<Float> fillAlphas(PDFormXObject form) throws IOException {
    PDResources resources = form.getResources();
    List<Float> alphas = new ArrayList<>();
    for (COSName name : resources.getExtGStateNames()) {
      alphas.add(resources.getExtGState(name).getNonStrokingAlphaConstant());
    }
    return alphas;
  }

  private static String png(int width, int height) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
    return Base64.getEncoder().encodeToString(out.toByteArray());
  }

  private static int count(Iterable<?> items) {
    int count = 0;
    for (Object item : items) {
      count++;
    }
    return count;
  }

  private static int count(String text, String part) {
    int count = 0;
    for (int index = text.indexOf(part); index >= 0; index = text.indexOf(part, index + 1)) {
      count++;
    }
    return count;
  }
}
