package dev.paperloom.pdf.svg;

import dev.paperloom.pdf.image.ImageLimits;
import dev.paperloom.pdf.text.FontFace;
import dev.paperloom.pdf.text.FontSession;
import dev.paperloom.pdf.text.ShapedText;
import dev.paperloom.pdf.text.TextStyle;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBoolean;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSInteger;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.shading.PDShading;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream;
import org.apache.pdfbox.util.Matrix;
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
 *   <li>切り抜き：clip-path（clipPath の中の図形）
 *   <li>文字：text・tspan（帳票の書体で描く。font-family に Mincho・明朝・serif があれば明朝、Maru があれば丸ゴシック）
 *   <li>画像：image（data: の PNG・JPEG）
 *   <li>CSS：style 要素の .class・要素名・#id の規則と、style 属性
 * </ul>
 *
 * フィルタ・マスク・パターン・マーカーは描かない。
 *
 * <p>SVG は外から差し替えられるデータなので、次のように扱って、どんな SVG でもスタックやメモリを使い果たさない。
 *
 * <ul>
 *   <li>書き誤り（読めない数・色・パスのデータの誤り）は、ブラウザと同じく、その指定を無視するか誤りの手前までを描く
 *   <li>自分や互いを参照する use は描かない
 *   <li>要素の入れ子の深さ（{@link #MAX_DEPTH}）と描く量（{@link #MAX_DRAW_WORK}）に上限を設け、超える SVG は
 *       読み込みの誤り（IllegalArgumentException）にする。呼ぶ側は「画像なし」として扱う
 * </ul>
 */
public final class SvgRenderer {

  private static final double KAPPA = 0.5522847498;

  /**
   * 要素の入れ子の深さの上限（use で参照した先をたどる深さを含む）。描くときは要素ごとに関数を呼び重ねるので、
   * 上限がないと 1 万段ほどの入れ子でスタックを使い果たす。作図ソフトの SVG の入れ子は数十段までなので、
   * アプリのサーバの深い呼び出しの中で描いても足りる 256 段にした。
   */
  static final int MAX_DEPTH = 256;

  /**
   * 描く量（要素・パスの命令・文字・グラデーションの色の区切りの数）の上限。use は参照した先を何度でも描くので、
   * 1KB ほどの SVG でも 10 個ずつ 7 段に参照すると 1 千万個の図形（1GB 近い PDF）になる。PDF から変換した細かい
   * 図面でも数十万ほどなので、その数倍にした（PDF の中身で数十 MB まで）。
   */
  static final long MAX_DRAW_WORK = 2_000_000;

  /**
   * CSS の規則を要素に当てはめる回数（規則の数 × 要素の数）の上限。数万の規則と数万の要素を書いた SVG で、
   * 時間がかかりすぎないようにする。
   */
  static final long MAX_CSS_MATCHES = 20_000_000;

  private final Document document;
  private final PDDocument pdf;
  private final FontSession fonts;
  private final Map<String, Element> ids = new HashMap<>();
  private final List<CssRule> cssRules = new ArrayList<>();
  private final double[] viewBox;
  /** viewBox の幅か高さが 0（SVG の仕様で、何も描かない）。 */
  private final boolean empty;
  private final String preserveAspectRatio;

  // ---- 描くときの状態（toForm のたびに初めに戻す） ----
  private int depth;
  private long work;
  private long cssMatches;
  /** いま描いている use の参照先。参照の輪（自分や互いを参照する use）を見つける。 */
  private final Set<Element> expanding = Collections.newSetFromMap(new IdentityHashMap<>());
  /**
   * 埋め込みの画像（image 要素ごと）。use で同じ画像を何度も描くときに、そのたびに画像を読み直して PDF に
   * 入れ直さないようにする（大きな画像を use で繰り返すと、時間も PDF の大きさも参照の数だけ増える）。
   * 読めなかった画像は null を入れておく。
   */
  private final Map<Element, PDImageXObject> images = new IdentityHashMap<>();

  private record CssRule(String selector, Map<String, String> declarations) {}

  private SvgRenderer(Document document, PDDocument pdf, FontSession fonts) {
    this.document = document;
    this.pdf = pdf;
    this.fonts = fonts;
    Element root = document.getDocumentElement();
    collect(root, 1);
    // ルートの幅・高さの百分率は、置く先（帳票の枠）に対する割合で、SVG の中では決まらない。指定がないものとして扱う。
    double width = SvgGeometry.length(root.getAttribute("width"), 0);
    double height = SvgGeometry.length(root.getAttribute("height"), 0);
    double[] box = viewBoxOf(root);
    this.empty = box != null && (box[2] == 0 || box[3] == 0);
    if (box != null && !empty) {
      this.viewBox = box;
    } else {
      this.viewBox =
          new double[] {
            0, 0, width > 0 ? width : SvgStyle.DEFAULT_VIEWPORT_WIDTH, height > 0 ? height : SvgStyle.DEFAULT_VIEWPORT_HEIGHT
          };
    }
    this.preserveAspectRatio = root.getAttribute("preserveAspectRatio");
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

  /**
   * フォーム XObject にする。座標は viewBox の大きさ（左下が原点、上が正）で、中で SVG の座標（左上が原点）に直す。
   *
   * <p>書き込みには、文書を知っている PDPageContentStream を使う（PDAppearanceStream はフォーム XObject の一種）。
   * 文書を知らない書き込み先では、SVG の文字にだけ使った書体が、保存のときの埋め込みから漏れる。
   */
  public PDFormXObject toForm() throws IOException {
    depth = 0;
    work = 0;
    cssMatches = 0;
    expanding.clear();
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
      children(root, SvgStyle.of(root, base, css(root)), out);
    }
    return form;
  }

  /**
   * viewBox の4つの数。書かれていない・読めない・幅か高さが負・単精度（PDF の数）に収まらないときは null
   * （SVG の仕様で、誤った viewBox は書かれていないものとして扱う）。幅か高さが 0 なら、そのまま返す（何も描かない）。
   */
  private static double[] viewBoxOf(Element element) {
    double[] box = SvgGeometry.allNumbers(element.getAttribute("viewBox"));
    if (box == null || box.length != 4 || box[2] < 0 || box[3] < 0) {
      return null;
    }
    boolean usable = SvgGeometry.isUsable(box[0] + box[2]) && SvgGeometry.isUsable(box[1] + box[3]);
    return usable ? box : null;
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
    if (tag(element).equals("style")) {
      parseCss(ownText(element));
    }
    for (Element child : elements(element)) {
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

  /** CSS の注釈（／＊ … ＊／）を除く。閉じない注釈は最後までを注釈とする。正規表現では、閉じない注釈が多いと時間がかかる。 */
  private static String withoutComments(String text) {
    StringBuilder result = new StringBuilder();
    int position = 0;
    while (position < text.length()) {
      int open = text.indexOf("/*", position);
      if (open < 0) {
        result.append(text, position, text.length());
        break;
      }
      result.append(text, position, open);
      int close = text.indexOf("*/", open + 2);
      position = close < 0 ? text.length() : close + 2;
    }
    return result.toString();
  }

  private void parseCss(String text) {
    String cleaned = withoutComments(text);
    int position = 0;
    while (true) {
      int open = cleaned.indexOf('{', position);
      int close = cleaned.indexOf('}', open + 1);
      if (open < 0 || close < 0) {
        return;
      }
      Map<String, String> declarations = SvgStyle.declarations(cleaned.substring(open + 1, close));
      for (String selector : cleaned.substring(position, open).split(",")) {
        if (!selector.isBlank()) {
          cssRules.add(new CssRule(selector.trim(), declarations));
        }
      }
      position = close + 1;
    }
  }

  /** 要素に当てはまる CSS の宣言（後の規則ほど優先）。 */
  private Map<String, String> css(Element element) {
    Map<String, String> result = new LinkedHashMap<>();
    if (cssRules.isEmpty()) {
      return result;
    }
    cssMatches += cssRules.size();
    if (cssMatches > MAX_CSS_MATCHES) {
      throw new IllegalArgumentException("SVG の CSS の規則と要素が多すぎます");
    }
    String tag = tag(element);
    String id = element.getAttribute("id");
    List<String> classes = List.of(element.getAttribute("class").trim().split("\\s+"));
    for (CssRule rule : cssRules) {
      if (matches(rule.selector(), tag, id, classes)) {
        result.putAll(rule.declarations());
      }
    }
    return result;
  }

  private static boolean matches(String selector, String tag, String id, List<String> classes) {
    if (selector.contains(" ") || selector.contains(">")) {
      return false;
    }
    if (selector.startsWith("#")) {
      return selector.substring(1).equals(id);
    }
    int dot = selector.indexOf('.');
    String tagPart = dot < 0 ? selector : selector.substring(0, dot);
    if (!tagPart.isEmpty() && !tagPart.equals("*") && !tagPart.equals(tag)) {
      return false;
    }
    if (dot < 0) {
      return true;
    }
    for (String name : selector.substring(dot + 1).split("\\.")) {
      if (!classes.contains(name)) {
        return false;
      }
    }
    return true;
  }

  // ---- 描画 ----

  private void children(Element parent, SvgStyle style, PDPageContentStream out) throws IOException {
    for (Element child : elements(parent)) {
      element(child, style, out);
    }
  }

  private void element(Element element, SvgStyle parentStyle, PDPageContentStream out) throws IOException {
    String tag = tag(element);
    switch (tag) {
      case "defs", "symbol", "clipPath", "linearGradient", "radialGradient", "style", "title", "desc", "metadata", "mask",
          "pattern", "filter", "marker" -> {
        return;
      }
      default -> {
        // 描く要素。
      }
    }
    if (depth >= MAX_DEPTH) {
      throw new IllegalArgumentException("SVG の use の参照が深すぎます（" + MAX_DEPTH + " 段まで）");
    }
    count(1);
    SvgStyle style = SvgStyle.of(element, parentStyle, css(element));
    if (style.displayNone) {
      return;
    }
    Matrix transform = element.hasAttribute("transform") ? SvgGeometry.transform(element.getAttribute("transform")) : null;
    if (transform != null && !SvgGeometry.isUsable(transform)) {
      // 変換を重ねて単精度（PDF の数）に収まらなくなった要素は、描ける位置にない。
      return;
    }
    depth++;
    out.saveGraphicsState();
    if (transform != null) {
      out.transform(transform);
    }
    if (style.clipPath != null) {
      clip(style.clipPath, style, out);
    }
    switch (tag) {
      case "g", "a", "switch" -> children(element, style, out);
      case "svg" -> nestedSvg(element, style, out);
      case "use" -> use(element, style, out);
      case "path" -> shape(SvgGeometry.path(element.getAttribute("d")), style, out, true);
      case "rect" -> shape(rect(element, style), style, out, true);
      case "circle", "ellipse" -> shape(ellipse(element, tag.equals("circle"), style), style, out, true);
      case "line" -> shape(line(element, style), style, out, false);
      case "polyline", "polygon" -> shape(poly(element, tag.equals("polygon")), style, out, true);
      case "text" -> text(element, style, out);
      case "image" -> image(element, style, out);
      default -> {
        // 扱わない要素は描かない。
      }
    }
    out.restoreGraphicsState();
    depth--;
  }

  /** 描く量を数え、上限を超えたら読み込みの誤りにする（use で同じ図形を何度も描く SVG を止める）。 */
  private void count(long amount) {
    work += amount;
    if (work > MAX_DRAW_WORK) {
      throw new IllegalArgumentException("SVG の描く量が多すぎます（要素・パスの命令・文字で " + MAX_DRAW_WORK + " まで）");
    }
  }

  private void nestedSvg(Element element, SvgStyle style, PDPageContentStream out) throws IOException {
    double x = SvgGeometry.length(element.getAttribute("x"), 0, style.viewportWidth());
    double y = SvgGeometry.length(element.getAttribute("y"), 0, style.viewportHeight());
    double width = SvgGeometry.length(element.getAttribute("width"), -1, style.viewportWidth());
    double height = SvgGeometry.length(element.getAttribute("height"), -1, style.viewportHeight());
    double[] box = viewBoxOf(element);
    if (isZero(element, "width", width) || isZero(element, "height", height) || isEmpty(box)) {
      // 幅・高さ・viewBox の大きさが 0 の入れ子の svg は、SVG の仕様で描かない。
      return;
    }
    out.transform(SvgGeometry.matrix(1, 0, 0, 1, x, y));
    viewport(box, width, height, style, out);
    children(element, style, out);
  }

  private void use(Element element, SvgStyle style, PDPageContentStream out) throws IOException {
    Element target = ids.get(href(element));
    // 自分を含む要素や、いま参照をたどっている要素を参照する use は、参照の輪になるので描かない（SVG の仕様の誤り）。
    if (target == null || isSelfOrAncestor(target, element) || !expanding.add(target)) {
      return;
    }
    try {
      double x = SvgGeometry.length(element.getAttribute("x"), 0, style.viewportWidth());
      double y = SvgGeometry.length(element.getAttribute("y"), 0, style.viewportHeight());
      out.transform(SvgGeometry.matrix(1, 0, 0, 1, x, y));
      if (tag(target).equals("symbol")) {
        SvgStyle symbolStyle = SvgStyle.of(target, style, css(target));
        double[] box = viewBoxOf(target);
        double width = SvgGeometry.length(element.getAttribute("width"), -1, style.viewportWidth());
        double height = SvgGeometry.length(element.getAttribute("height"), -1, style.viewportHeight());
        if (isZero(element, "width", width) || isZero(element, "height", height) || isEmpty(box)) {
          return;
        }
        viewport(box, width, height, symbolStyle, out);
        children(target, symbolStyle, out);
      } else {
        element(target, style, out);
      }
    } finally {
      expanding.remove(target);
    }
  }

  /**
   * 入れ子の svg・symbol のビューポート。viewBox と幅・高さがあれば viewBox を枠に合わせる。中の長さの百分率は
   * viewBox（なければ幅・高さ）に対する割合にする。
   */
  private static void viewport(double[] box, double width, double height, SvgStyle style, PDPageContentStream out)
      throws IOException {
    if (box != null && width > 0 && height > 0) {
      Matrix matrix =
          SvgGeometry.matrix(width / box[2], 0, 0, height / box[3], -box[0] * width / box[2], -box[1] * height / box[3]);
      if (SvgGeometry.isUsable(matrix)) {
        out.transform(matrix);
      }
    }
    if (box != null) {
      style.viewport = new double[] {box[2], box[3]};
    } else if (width > 0 && height > 0) {
      style.viewport = new double[] {width, height};
    }
  }

  /** 幅・高さが 0 と書かれているか（SVG の仕様で描かない）。負の値は誤りなので、書かれていないものとして扱う。 */
  private static boolean isZero(Element element, String name, double value) {
    return element.hasAttribute(name) && value == 0;
  }

  private static boolean isEmpty(double[] box) {
    return box != null && (box[2] == 0 || box[3] == 0);
  }

  private static boolean isSelfOrAncestor(Element candidate, Element element) {
    for (Node node = element; node != null; node = node.getParentNode()) {
      if (node == candidate) {
        return true;
      }
    }
    return false;
  }

  private void clip(String id, SvgStyle style, PDPageContentStream out) throws IOException {
    Element clip = ids.get(id);
    if (clip == null) {
      return;
    }
    boolean any = false;
    for (Element child : elements(clip)) {
      List<SvgGeometry.Segment> segments =
          switch (tag(child)) {
            case "path" -> SvgGeometry.path(child.getAttribute("d"));
            case "rect" -> rect(child, style);
            case "circle" -> ellipse(child, true, style);
            case "ellipse" -> ellipse(child, false, style);
            case "polygon" -> poly(child, true);
            default -> List.of();
          };
      if (child.hasAttribute("transform")) {
        segments = transformed(segments, SvgGeometry.transform(child.getAttribute("transform")));
      }
      any |= addPath(segments, out);
    }
    if (any) {
      out.clip();
    }
  }

  /** 図形を塗り、線を引く。グラデーションは図形で切り抜いてから描く。 */
  private void shape(List<SvgGeometry.Segment> segments, SvgStyle style, PDPageContentStream out, boolean fillable)
      throws IOException {
    if (!style.visible || segments.isEmpty()) {
      return;
    }
    boolean fill = fillable && !style.fill.isNone();
    boolean stroke = !style.stroke.isNone() && style.strokeWidth > 0;
    if (fill) {
      if (style.fill.gradientId() != null) {
        out.saveGraphicsState();
        if (addPath(segments, out)) {
          if (style.evenOdd) {
            out.clipEvenOdd();
          } else {
            out.clip();
          }
          gradient(style.fill.gradientId(), bounds(segments), style.opacity * style.fillOpacity, out);
        }
        out.restoreGraphicsState();
      } else {
        out.saveGraphicsState();
        SvgColor color = style.fill.color();
        alpha(style.opacity * style.fillOpacity * color.alpha(), out);
        out.setNonStrokingColor(color.red(), color.green(), color.blue());
        if (addPath(segments, out)) {
          if (style.evenOdd) {
            out.fillEvenOdd();
          } else {
            out.fill();
          }
        }
        out.restoreGraphicsState();
      }
    }
    if (stroke && style.stroke.color() != null) {
      out.saveGraphicsState();
      SvgColor color = style.stroke.color();
      alpha(style.opacity * style.strokeOpacity * color.alpha(), out);
      out.setStrokingColor(color.red(), color.green(), color.blue());
      out.setLineWidth((float) style.strokeWidth);
      out.setLineCapStyle(style.lineCap);
      out.setLineJoinStyle(style.lineJoin);
      out.setMiterLimit((float) style.miterLimit);
      if (style.dashArray.length > 0) {
        float[] dash = new float[style.dashArray.length % 2 == 0 ? style.dashArray.length : style.dashArray.length * 2];
        for (int index = 0; index < dash.length; index++) {
          dash[index] = (float) style.dashArray[index % style.dashArray.length];
        }
        out.setLineDashPattern(dash, (float) style.dashOffset);
      }
      if (addPath(segments, out)) {
        out.stroke();
      }
      out.restoreGraphicsState();
    }
  }

  private static void alpha(double alpha, PDPageContentStream out) throws IOException {
    if (alpha >= 1) {
      return;
    }
    PDExtendedGraphicsState state = new PDExtendedGraphicsState();
    state.setNonStrokingAlphaConstant((float) alpha);
    state.setStrokingAlphaConstant((float) alpha);
    out.setGraphicsStateParameters(state);
  }

  /**
   * パスを足す。描くものがあれば true。図形の位置と大きさを足し合わせて単精度（PDF の数）に収まらなくなった命令からは
   * 書かない（パスのデータの誤りと同じく、手前までを描く）。
   */
  private boolean addPath(List<SvgGeometry.Segment> segments, PDPageContentStream out) throws IOException {
    count(segments.size());
    boolean any = false;
    boolean open = false;
    for (SvgGeometry.Segment segment : segments) {
      double[] p = segment.points();
      if (!usable(p)) {
        break;
      }
      switch (segment.type()) {
        case 'M' -> {
          out.moveTo((float) p[0], (float) p[1]);
          open = true;
        }
        case 'L' -> {
          if (open) {
            out.lineTo((float) p[0], (float) p[1]);
            any = true;
          }
        }
        case 'C' -> {
          if (open) {
            out.curveTo((float) p[0], (float) p[1], (float) p[2], (float) p[3], (float) p[4], (float) p[5]);
            any = true;
          }
        }
        default -> {
          if (open) {
            out.closePath();
          }
        }
      }
    }
    return any;
  }

  private static boolean usable(double[] values) {
    for (double value : values) {
      if (!SvgGeometry.isUsable(value)) {
        return false;
      }
    }
    return true;
  }

  private static List<SvgGeometry.Segment> transformed(List<SvgGeometry.Segment> segments, Matrix matrix) {
    List<SvgGeometry.Segment> result = new ArrayList<>();
    for (SvgGeometry.Segment segment : segments) {
      double[] p = segment.points().clone();
      for (int index = 0; index + 1 < p.length; index += 2) {
        double x = p[index];
        double y = p[index + 1];
        p[index] = matrix.getScaleX() * x + matrix.getShearX() * y + matrix.getTranslateX();
        p[index + 1] = matrix.getShearY() * x + matrix.getScaleY() * y + matrix.getTranslateY();
      }
      result.add(new SvgGeometry.Segment(segment.type(), p));
    }
    return result;
  }

  private static double[] bounds(List<SvgGeometry.Segment> segments) {
    double minX = Double.MAX_VALUE;
    double minY = Double.MAX_VALUE;
    double maxX = -Double.MAX_VALUE;
    double maxY = -Double.MAX_VALUE;
    for (SvgGeometry.Segment segment : segments) {
      double[] p = segment.points();
      for (int index = 0; index + 1 < p.length; index += 2) {
        minX = Math.min(minX, p[index]);
        maxX = Math.max(maxX, p[index]);
        minY = Math.min(minY, p[index + 1]);
        maxY = Math.max(maxY, p[index + 1]);
      }
    }
    return new double[] {minX, minY, maxX - minX, maxY - minY};
  }

  // ---- 図形 ----

  // 図形の長さの百分率は、横の長さは幅、縦の長さは高さ、どちらでもない長さ（半径）は対角線に対する割合にする。

  private static List<SvgGeometry.Segment> rect(Element element, SvgStyle style) {
    double x = SvgGeometry.length(element.getAttribute("x"), 0, style.viewportWidth());
    double y = SvgGeometry.length(element.getAttribute("y"), 0, style.viewportHeight());
    double w = SvgGeometry.length(element.getAttribute("width"), 0, style.viewportWidth());
    double h = SvgGeometry.length(element.getAttribute("height"), 0, style.viewportHeight());
    if (w <= 0 || h <= 0) {
      return List.of();
    }
    double rx = SvgGeometry.length(element.getAttribute("rx"), -1, style.viewportWidth());
    double ry = SvgGeometry.length(element.getAttribute("ry"), -1, style.viewportHeight());
    if (rx < 0) {
      rx = Math.max(ry, 0);
    }
    if (ry < 0) {
      ry = rx;
    }
    rx = Math.min(rx, w / 2);
    ry = Math.min(ry, h / 2);
    List<SvgGeometry.Segment> segments = new ArrayList<>();
    if (rx == 0 || ry == 0) {
      segments.add(new SvgGeometry.Segment('M', new double[] {x, y}));
      segments.add(new SvgGeometry.Segment('L', new double[] {x + w, y}));
      segments.add(new SvgGeometry.Segment('L', new double[] {x + w, y + h}));
      segments.add(new SvgGeometry.Segment('L', new double[] {x, y + h}));
      segments.add(new SvgGeometry.Segment('Z', new double[0]));
      return segments;
    }
    double kx = rx * KAPPA;
    double ky = ry * KAPPA;
    segments.add(new SvgGeometry.Segment('M', new double[] {x + rx, y}));
    segments.add(new SvgGeometry.Segment('L', new double[] {x + w - rx, y}));
    segments.add(new SvgGeometry.Segment('C', new double[] {x + w - rx + kx, y, x + w, y + ry - ky, x + w, y + ry}));
    segments.add(new SvgGeometry.Segment('L', new double[] {x + w, y + h - ry}));
    segments.add(new SvgGeometry.Segment('C', new double[] {x + w, y + h - ry + ky, x + w - rx + kx, y + h, x + w - rx, y + h}));
    segments.add(new SvgGeometry.Segment('L', new double[] {x + rx, y + h}));
    segments.add(new SvgGeometry.Segment('C', new double[] {x + rx - kx, y + h, x, y + h - ry + ky, x, y + h - ry}));
    segments.add(new SvgGeometry.Segment('L', new double[] {x, y + ry}));
    segments.add(new SvgGeometry.Segment('C', new double[] {x, y + ry - ky, x + rx - kx, y, x + rx, y}));
    segments.add(new SvgGeometry.Segment('Z', new double[0]));
    return segments;
  }

  private static List<SvgGeometry.Segment> ellipse(Element element, boolean circle, SvgStyle style) {
    double cx = SvgGeometry.length(element.getAttribute("cx"), 0, style.viewportWidth());
    double cy = SvgGeometry.length(element.getAttribute("cy"), 0, style.viewportHeight());
    double rx =
        circle
            ? SvgGeometry.length(element.getAttribute("r"), 0, style.viewportDiagonal())
            : SvgGeometry.length(element.getAttribute("rx"), 0, style.viewportWidth());
    double ry = circle ? rx : SvgGeometry.length(element.getAttribute("ry"), 0, style.viewportHeight());
    if (rx <= 0 || ry <= 0) {
      return List.of();
    }
    double kx = rx * KAPPA;
    double ky = ry * KAPPA;
    List<SvgGeometry.Segment> segments = new ArrayList<>();
    segments.add(new SvgGeometry.Segment('M', new double[] {cx + rx, cy}));
    segments.add(new SvgGeometry.Segment('C', new double[] {cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry}));
    segments.add(new SvgGeometry.Segment('C', new double[] {cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy}));
    segments.add(new SvgGeometry.Segment('C', new double[] {cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry}));
    segments.add(new SvgGeometry.Segment('C', new double[] {cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy}));
    segments.add(new SvgGeometry.Segment('Z', new double[0]));
    return segments;
  }

  private static List<SvgGeometry.Segment> line(Element element, SvgStyle style) {
    double width = style.viewportWidth();
    double height = style.viewportHeight();
    return List.of(
        new SvgGeometry.Segment(
            'M',
            new double[] {
              SvgGeometry.length(element.getAttribute("x1"), 0, width), SvgGeometry.length(element.getAttribute("y1"), 0, height)
            }),
        new SvgGeometry.Segment(
            'L',
            new double[] {
              SvgGeometry.length(element.getAttribute("x2"), 0, width), SvgGeometry.length(element.getAttribute("y2"), 0, height)
            }));
  }

  private static List<SvgGeometry.Segment> poly(Element element, boolean closed) {
    double[] points = SvgGeometry.numbers(element.getAttribute("points"));
    List<SvgGeometry.Segment> segments = new ArrayList<>();
    for (int index = 0; index + 1 < points.length; index += 2) {
      segments.add(new SvgGeometry.Segment(index == 0 ? 'M' : 'L', new double[] {points[index], points[index + 1]}));
    }
    if (closed && !segments.isEmpty()) {
      segments.add(new SvgGeometry.Segment('Z', new double[0]));
    }
    return segments;
  }

  // ---- グラデーション ----

  private void gradient(String id, double[] box, double alpha, PDPageContentStream out) throws IOException {
    Element element = ids.get(id);
    if (element == null) {
      return;
    }
    boolean radial = tag(element).equals("radialGradient");
    List<double[]> stops = stops(element);
    if (stops.isEmpty()) {
      return;
    }
    count(stops.size());
    Element source = element;
    boolean userSpace = "userSpaceOnUse".equals(attribute(source, "gradientUnits"));
    if (!userSpace && (!(box[2] > 0) || !(box[3] > 0))) {
      // 図形の囲みを基準にするグラデーションは、囲みの幅か高さが 0 の図形（水平な線など）では描かない（SVG の仕様）。
      return;
    }
    String transform = attribute(source, "gradientTransform");
    Matrix gradientMatrix = transform == null ? null : SvgGeometry.transform(transform);
    if (gradientMatrix != null && !SvgGeometry.isUsable(gradientMatrix)) {
      return;
    }
    out.saveGraphicsState();
    alpha(alpha, out);
    if (!userSpace) {
      out.transform(SvgGeometry.matrix(box[2], 0, 0, box[3], box[0], box[1]));
    }
    if (gradientMatrix != null) {
      out.transform(gradientMatrix);
    }
    COSDictionary dictionary = new COSDictionary();
    dictionary.setItem(COSName.COLORSPACE, COSName.DEVICERGB);
    COSArray coords = new COSArray();
    if (radial) {
      double cx = coordinate(source, "cx", userSpace, 0.5);
      double cy = coordinate(source, "cy", userSpace, 0.5);
      double r = coordinate(source, "r", userSpace, 0.5);
      double fx = attribute(source, "fx") == null ? cx : coordinate(source, "fx", userSpace, cx);
      double fy = attribute(source, "fy") == null ? cy : coordinate(source, "fy", userSpace, cy);
      dictionary.setInt(COSName.SHADING_TYPE, PDShading.SHADING_TYPE3);
      for (double value : new double[] {fx, fy, 0, cx, cy, r}) {
        coords.add(new COSFloat((float) value));
      }
    } else {
      dictionary.setInt(COSName.SHADING_TYPE, PDShading.SHADING_TYPE2);
      for (double value :
          new double[] {
            coordinate(source, "x1", userSpace, 0), coordinate(source, "y1", userSpace, 0),
            coordinate(source, "x2", userSpace, 1), coordinate(source, "y2", userSpace, 0)
          }) {
        coords.add(new COSFloat((float) value));
      }
    }
    dictionary.setItem(COSName.COORDS, coords);
    COSArray extend = new COSArray();
    extend.add(COSBoolean.TRUE);
    extend.add(COSBoolean.TRUE);
    dictionary.setItem(COSName.EXTEND, extend);
    dictionary.setItem(COSName.FUNCTION, stitching(stops));
    out.shadingFill(PDShading.create(dictionary));
    out.restoreGraphicsState();
  }

  /** 属性の値。なければ href の先（グラデーションの継承）から探す。 */
  private String attribute(Element element, String name) {
    Element current = element;
    for (int depth = 0; current != null && depth < 8; depth++) {
      if (current.hasAttribute(name)) {
        return current.getAttribute(name);
      }
      current = ids.get(href(current));
    }
    return null;
  }

  private double coordinate(Element element, String name, boolean userSpace, double fallback) {
    String value = attribute(element, name);
    if (value == null) {
      return userSpace && fallback != 0 ? fallback * (name.startsWith("x") || name.equals("cx") || name.equals("fx") ? viewBox[2] : viewBox[3]) : fallback;
    }
    String text = value.trim();
    if (text.endsWith("%")) {
      double fraction = SvgGeometry.length(text.substring(0, text.length() - 1), 0) / 100;
      boolean horizontal = name.startsWith("x") || name.equals("cx") || name.equals("fx");
      return userSpace ? fraction * (horizontal ? viewBox[2] : viewBox[3]) : fraction;
    }
    return SvgGeometry.length(text, fallback);
  }

  /** 色の区切り（offset, r, g, b）。stop がなければ href の先から。 */
  private List<double[]> stops(Element element) {
    Element current = element;
    for (int depth = 0; current != null && depth < 8; depth++) {
      List<double[]> stops = new ArrayList<>();
      double previous = 0;
      for (Element child : elements(current)) {
        if (!tag(child).equals("stop")) {
          continue;
        }
        Map<String, String> style = SvgStyle.declarations(child.getAttribute("style"));
        String offsetText = child.getAttribute("offset").trim();
        double offset =
            offsetText.endsWith("%") ? SvgGeometry.length(offsetText.substring(0, offsetText.length() - 1), 0) / 100 : SvgGeometry.length(offsetText, 0);
        offset = Math.max(previous, Math.min(1, offset));
        previous = offset;
        String colorText = style.getOrDefault("stop-color", child.hasAttribute("stop-color") ? child.getAttribute("stop-color") : "black");
        SvgColor color = SvgColor.parse(colorText, SvgColor.BLACK);
        color = color == null ? SvgColor.BLACK : color;
        stops.add(new double[] {offset, color.red(), color.green(), color.blue()});
      }
      if (!stops.isEmpty()) {
        return stops;
      }
      current = ids.get(href(current));
    }
    return List.of();
  }

  /** 色の区切りを、0〜1 をつなぐ関数（Type 3 の継ぎ合わせ）にする。 */
  private static COSDictionary stitching(List<double[]> stops) {
    List<double[]> points = new ArrayList<>(stops);
    if (points.get(0)[0] > 0) {
      double[] first = points.get(0).clone();
      first[0] = 0;
      points.add(0, first);
    }
    if (points.get(points.size() - 1)[0] < 1) {
      double[] last = points.get(points.size() - 1).clone();
      last[0] = 1;
      points.add(last);
    }
    if (points.size() == 1) {
      double[] only = points.get(0).clone();
      only[0] = 1;
      points.add(only);
    }
    COSArray functions = new COSArray();
    COSArray bounds = new COSArray();
    COSArray encode = new COSArray();
    for (int index = 0; index + 1 < points.size(); index++) {
      functions.add(exponential(points.get(index), points.get(index + 1)));
      if (index > 0) {
        bounds.add(new COSFloat((float) points.get(index)[0]));
      }
      encode.add(COSInteger.ZERO);
      encode.add(COSInteger.ONE);
    }
    COSDictionary function = new COSDictionary();
    function.setInt(COSName.FUNCTION_TYPE, 3);
    function.setItem(COSName.DOMAIN, range(0, 1));
    function.setItem(COSName.FUNCTIONS, functions);
    function.setItem(COSName.BOUNDS, bounds);
    function.setItem(COSName.ENCODE, encode);
    return function;
  }

  private static COSDictionary exponential(double[] from, double[] to) {
    COSDictionary function = new COSDictionary();
    function.setInt(COSName.FUNCTION_TYPE, 2);
    function.setItem(COSName.DOMAIN, range(0, 1));
    COSArray c0 = new COSArray();
    COSArray c1 = new COSArray();
    for (int index = 1; index < 4; index++) {
      c0.add(new COSFloat((float) from[index]));
      c1.add(new COSFloat((float) to[index]));
    }
    function.setItem(COSName.C0, c0);
    function.setItem(COSName.C1, c1);
    function.setInt(COSName.N, 1);
    return function;
  }

  private static COSArray range(int from, int to) {
    COSArray array = new COSArray();
    array.add(COSInteger.get(from));
    array.add(COSInteger.get(to));
    return array;
  }

  // ---- 文字と画像 ----

  private void text(Element element, SvgStyle style, PDPageContentStream out) throws IOException {
    double[] position = {first(element, "x", 0), first(element, "y", 0)};
    textRun(element, style, position, out);
  }

  private void textRun(Element element, SvgStyle style, double[] position, PDPageContentStream out) throws IOException {
    NodeList nodes = element.getChildNodes();
    for (int index = 0; index < nodes.getLength(); index++) {
      Node node = nodes.item(index);
      if (node.getNodeType() == Node.TEXT_NODE) {
        String text = node.getTextContent().replaceAll("\\s+", " ");
        if (!text.isBlank()) {
          position[0] = drawText(text, style, position[0], position[1], out);
        }
      } else if (node instanceof Element child && tag(child).equals("tspan")) {
        SvgStyle childStyle = SvgStyle.of(child, style, css(child));
        if (child.hasAttribute("x")) {
          position[0] = first(child, "x", position[0]);
        }
        if (child.hasAttribute("y")) {
          position[1] = first(child, "y", position[1]);
        }
        position[0] += first(child, "dx", 0);
        position[1] += first(child, "dy", 0);
        textRun(child, childStyle, position, out);
      }
    }
  }

  /** 1行の文字を描き、次の文字の位置（x）を返す。 */
  private double drawText(String text, SvgStyle style, double x, double y, PDPageContentStream out) throws IOException {
    count(text.length());
    if (!style.visible || style.fill.color() == null || fonts == null || !SvgGeometry.isUsable(x) || !SvgGeometry.isUsable(y)) {
      return x;
    }
    TextStyle textStyle = new TextStyle(fontKeyOf(style.fontFamily), style.bold, style.fontSize * 0.75, 1.2, 0);
    ShapedText shaped = ShapedText.shape(text, textStyle, fonts);
    double width = shaped.widthPx();
    double start =
        switch (style.textAnchor) {
          case "middle" -> x - width / 2;
          case "end" -> x - width;
          default -> x;
        };
    if (!SvgGeometry.isUsable(start) || !SvgGeometry.isUsable(start + width)) {
      return x;
    }
    out.saveGraphicsState();
    SvgColor color = style.fill.color();
    alpha(style.opacity * style.fillOpacity * color.alpha(), out);
    out.setNonStrokingColor(color.red(), color.green(), color.blue());
    double cursor = start;
    List<ShapedText.Glyph> glyphs = shaped.glyphs();
    int from = 0;
    while (from < glyphs.size()) {
      FontFace face = glyphs.get(from).face();
      int to = from + 1;
      while (to < glyphs.size() && glyphs.get(to).face() == face) {
        to++;
      }
      StringBuilder run = new StringBuilder();
      double runWidth = 0;
      for (int index = from; index < to; index++) {
        run.append(glyphs.get(index).text());
        runWidth += glyphs.get(index).advancePx();
      }
      if (face.hasGlyph(glyphs.get(from).codePoint()) && !run.toString().isBlank()) {
        out.beginText();
        out.setFont(face.pdfFont(), (float) style.fontSize);
        out.setTextMatrix(SvgGeometry.matrix(1, 0, 0, -1, cursor, y));
        out.showText(run.toString());
        out.endText();
      }
      cursor += runWidth;
      from = to;
    }
    out.restoreGraphicsState();
    return start + width;
  }

  /** font-family から帳票の書体のキーを選ぶ。 */
  private static String fontKeyOf(String family) {
    String text = family.toLowerCase(Locale.ROOT);
    if (text.contains("maru") || text.contains("rounded") || text.contains("丸")) {
      return "rounded";
    }
    if (text.contains("mincho") || text.contains("明朝") || (text.contains("serif") && !text.contains("sans"))) {
      return "mincho";
    }
    return "gothic";
  }

  /**
   * 埋め込みの画像（data: の PNG・JPEG）。壊れた base64・読めない画像・上限（ImageLimits）を超える画像は、
   * ブラウザと同じく描かない（SVG のほかの要素は描く）。
   */
  private void image(Element element, SvgStyle style, PDPageContentStream out) throws IOException {
    String href = href(element);
    if (href == null || !href.startsWith("data:")) {
      return;
    }
    int comma = href.indexOf(',');
    if (comma < 0 || !href.substring(0, comma).contains("base64")) {
      return;
    }
    if (!images.containsKey(element)) {
      images.put(element, embeddedImage(href.substring(comma + 1)));
    }
    PDImageXObject image = images.get(element);
    if (image == null) {
      return;
    }
    double x = SvgGeometry.length(element.getAttribute("x"), 0, style.viewportWidth());
    double y = SvgGeometry.length(element.getAttribute("y"), 0, style.viewportHeight());
    double w = SvgGeometry.length(element.getAttribute("width"), image.getWidth(), style.viewportWidth());
    double h = SvgGeometry.length(element.getAttribute("height"), image.getHeight(), style.viewportHeight());
    if (w <= 0 || h <= 0) {
      return;
    }
    if (!"none".equals(element.getAttribute("preserveAspectRatio").trim())) {
      double scale = Math.min(w / image.getWidth(), h / image.getHeight());
      double fitW = image.getWidth() * scale;
      double fitH = image.getHeight() * scale;
      x += (w - fitW) / 2;
      y += (h - fitH) / 2;
      w = fitW;
      h = fitH;
    }
    Matrix matrix = SvgGeometry.matrix(w, 0, 0, -h, x, y + h);
    if (SvgGeometry.isUsable(matrix)) {
      out.drawImage(image, matrix);
    }
  }

  /** base64 の画像を読む。読めないときは null。 */
  private PDImageXObject embeddedImage(String base64) {
    try {
      byte[] data = Base64.getMimeDecoder().decode(base64);
      ImageLimits.checkEncoded(data);
      return PDImageXObject.createFromByteArray(pdf, data, "svg-image");
    } catch (IOException | RuntimeException error) {
      // 壊れた画像で PDFBox が実行時例外を投げることもある。ブラウザと同じく、その画像だけを描かない。
      return null;
    }
  }

  // ---- 道具 ----

  private static double first(Element element, String name, double fallback) {
    double[] values = SvgGeometry.numbers(element.getAttribute(name));
    return values.length > 0 ? values[0] : fallback;
  }

  private static String href(Element element) {
    String value = element.hasAttribute("href") ? element.getAttribute("href") : element.getAttribute("xlink:href");
    if (value == null || value.isEmpty()) {
      return null;
    }
    return value.startsWith("#") ? value.substring(1) : value;
  }

  private static String tag(Element element) {
    String name = element.getTagName();
    int colon = name.indexOf(':');
    return colon < 0 ? name : name.substring(colon + 1);
  }

  private static List<Element> elements(Element parent) {
    List<Element> result = new ArrayList<>();
    NodeList nodes = parent.getChildNodes();
    for (int index = 0; index < nodes.getLength(); index++) {
      if (nodes.item(index) instanceof Element element) {
        result.add(element);
      }
    }
    return result;
  }
}
