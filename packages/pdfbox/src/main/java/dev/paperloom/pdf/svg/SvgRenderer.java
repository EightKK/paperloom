package dev.paperloom.pdf.svg;

import dev.paperloom.pdf.text.FontSession;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * SVG を PDF のフォーム XObject（ベクターのまま）にする。様式の線や飾り枠、PDF から変換した SVG を描くためのもので、
 * よく使う要素だけを扱う。
 *
 * <ul>
 *   <li>図形：path・rect（角の丸み）・circle・ellipse・line・polyline・polygon
 *   <li>まとまり：g・svg・use（symbol を含む）・a。defs の中は参照されたときだけ描く
 *   <li>塗りと線：色・不透明度・塗りの規則・線の太さ・端・角・破線、線形と円形のグラデーション（不透明度は使わない）
 *   <li>切り抜き：clip-path（clipPath の中の図形と use）
 *   <li>文字：text・tspan（帳票の書体で描く。font-family に Mincho・明朝・serif があれば明朝、Maru があれば丸ゴシック）
 *   <li>画像：image（data: の PNG・JPEG）
 *   <li>CSS：style 要素の .class・要素名・#id の規則と、style 属性
 * </ul>
 *
 * フィルタ・マスク・パターン・マーカーは描かない。ほかの使えない指定は、README の「SVG で使えない指定」に書く。
 *
 * <p>このクラスは SVG を読み（id と CSS を集め、viewBox を決める）、描くのは {@link SvgDrawing} に任せる。基本図形は
 * {@link SvgShapes}、パスは {@link SvgPath}、塗りと線は {@link SvgPainter}、切り抜きは {@link SvgClip}、グラデーションは {@link SvgGradients}、
 * 文字は {@link SvgText}（位置は {@link SvgTextLayout}）、画像は {@link SvgImages}、CSS は {@link SvgStyleSheet}、長さと変換は {@link SvgGeometry}、
 * 塗りと線の指定の継承は {@link SvgStyle} が扱う。
 *
 * <p>SVG は外から差し替えられるデータなので、次のように扱って、どんな SVG でもスタックやメモリを使い果たさない。
 *
 * <ul>
 *   <li>書き誤り（読めない数・色・パスのデータの誤り）は、ブラウザと同じく、その指定を無視するか誤りの手前までを描く
 *   <li>自分や互いを参照する use は描かない
 *   <li>要素の入れ子の深さ（{@link #MAX_DEPTH}）と描く量（{@link SvgDrawBudget#MAX_DRAW_WORK}）、CSS の規則を当てはめる回数
 *       （{@link SvgStyleSheet#MAX_CSS_MATCHES}）に上限を設け、超える SVG は
 *       読み込みの誤り（IllegalArgumentException）にする。呼ぶ側は「画像なし」として扱う
 * </ul>
 */
public final class SvgRenderer {

  /**
   * 要素の入れ子の深さの上限（use で参照した先をたどる深さを含む）。描くときは要素ごとに関数を呼び重ねるので、
   * 上限がないと 1 万段ほどの入れ子でスタックを使い果たす。作図ソフトの SVG の入れ子は数十段までなので、
   * アプリのサーバの深い呼び出しの中で描いても足りる 256 段にした。
   */
  static final int MAX_DEPTH = 256;

  private final Document document;
  private final PDDocument pdf;
  private final FontSession fonts;
  private final Map<String, Element> ids = new HashMap<>();
  private final SvgStyleSheet styleSheet = new SvgStyleSheet();
  private final SvgImages images;
  /** 描いた文字のうち、どの書体にもなくて描けなかった文字（重複なし）。 */
  private final Set<String> missingCharacters = new LinkedHashSet<>();
  private final double[] viewBox;
  /** viewBox の幅か高さが 0（SVG の仕様で、何も描かない）。 */
  private final boolean empty;
  private final String preserveAspectRatio;

  private SvgRenderer(Document document, PDDocument pdf, FontSession fonts) {
    this.document = document;
    this.pdf = pdf;
    this.fonts = fonts;
    Element root = document.getDocumentElement();
    collect(root, 1);
    // ルートの幅・高さの百分率は、置く先（帳票の枠）に対する割合で、SVG の中では決まらない。指定がないものとして扱う。
    double width = SvgGeometry.length(root.getAttribute("width"), 0);
    double height = SvgGeometry.length(root.getAttribute("height"), 0);
    double[] box = SvgViewport.viewBoxOf(root);
    this.empty = SvgViewport.isEmpty(box);
    if (box != null && !empty) {
      this.viewBox = box;
    } else {
      this.viewBox =
          new double[] {
            0, 0, width > 0 ? width : SvgStyle.DEFAULT_VIEWPORT_WIDTH, height > 0 ? height : SvgStyle.DEFAULT_VIEWPORT_HEIGHT
          };
    }
    this.preserveAspectRatio = root.getAttribute("preserveAspectRatio");
    this.images = new SvgImages(pdf);
  }

  /** SVG を読む。読めないときは IllegalArgumentException。 */
  public static SvgRenderer parse(byte[] data, PDDocument pdf, FontSession fonts) {
    try {
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
      factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
      factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
      factory.setXIncludeAware(false);
      factory.setNamespaceAware(false);
      DocumentBuilder builder = factory.newDocumentBuilder();
      builder.setErrorHandler(null);
      return new SvgRenderer(builder.parse(new ByteArrayInputStream(data)), pdf, fonts);
    } catch (Exception error) {
      throw new IllegalArgumentException("SVG を読めません：" + error.getMessage(), error);
    }
  }

  /** 縦横の比を決める幅（viewBox の幅）。 */
  public double width() {
    return viewBox[2];
  }

  public double height() {
    return viewBox[3];
  }

  /** ルートの preserveAspectRatio（空なら既定の xMidYMid meet）。 */
  public String preserveAspectRatio() {
    return preserveAspectRatio;
  }

  /** {@link #toForm} で描いた文字のうち、どの書体にもなくて描けなかった文字。 */
  public Set<String> missingCharacters() {
    return Collections.unmodifiableSet(missingCharacters);
  }

  /**
   * フォーム XObject にする。座標は viewBox の大きさ（左下が原点、上が正）で、中で SVG の座標（左上が原点）に直す。
   *
   * <p>書き込みには、文書を知っている PDPageContentStream を使う（PDAppearanceStream はフォーム XObject の一種）。
   * 文書を知らない書き込み先では、SVG の文字にだけ使った書体が、保存のときの埋め込みから漏れる。
   */
  public PDFormXObject toForm() throws IOException {
    styleSheet.prepare();
    PDAppearanceStream form = new PDAppearanceStream(pdf);
    form.setBBox(new PDRectangle(0, 0, (float) viewBox[2], (float) viewBox[3]));
    form.setResources(new PDResources());
    try (PDPageContentStream out = new PDPageContentStream(pdf, form)) {
      if (empty) {
        return form;
      }
      out.transform(SvgGeometry.matrix(1, 0, 0, -1, -viewBox[0], viewBox[1] + viewBox[3]));
      Element root = document.getDocumentElement();
      SvgStyle base = new SvgStyle();
      base.viewport = new double[] {viewBox[2], viewBox[3]};
      SvgStyle rootStyle = SvgStyle.of(root, base, styleSheet.declarationsOf(root));
      new SvgDrawing(ids, styleSheet, viewBox, fonts, images, missingCharacters, out).children(root, rootStyle);
    }
    return form;
  }

  // ---- 読み込み ----

  /** id と CSS を集める。入れ子が深すぎる SVG は、ここで読み込みの誤りにする（描くときの深さもこれで抑える）。 */
  private void collect(Element element, int level) {
    if (level > MAX_DEPTH) {
      throw new IllegalArgumentException("SVG の要素の入れ子が深すぎます（" + MAX_DEPTH + " 段まで）");
    }
    if (element.hasAttribute("id")) {
      ids.put(element.getAttribute("id"), element);
    }
    if (SvgElements.tag(element).equals("style")) {
      styleSheet.add(ownText(element));
    }
    for (Element child : SvgElements.elements(element)) {
      collect(child, level + 1);
    }
  }

  /** 要素のすぐ下の文字（style の中身）。子孫をたどらない（深い入れ子を関数の呼び重ねでたどらないため）。 */
  private static String ownText(Element element) {
    StringBuilder text = new StringBuilder();
    NodeList nodes = element.getChildNodes();
    for (int index = 0; index < nodes.getLength(); index++) {
      short type = nodes.item(index).getNodeType();
      if (type == Node.TEXT_NODE || type == Node.CDATA_SECTION_NODE) {
        text.append(nodes.item(index).getNodeValue());
      }
    }
    return text.toString();
  }
}
