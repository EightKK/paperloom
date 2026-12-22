package dev.paperloom.pdf.svg;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** SVG の要素を読む道具（要素名・参照先・子の要素）。描画・CSS・グラデーションで使う。 */
final class SvgElements {

  private SvgElements() {}

  /** use・image・グラデーションの参照先（href か xlink:href）。# で始まれば id にする。なければ null。 */
  static String href(Element element) {
    String value = element.hasAttribute("href") ? element.getAttribute("href") : element.getAttribute("xlink:href");
    if (value == null || value.isEmpty()) {
      return null;
    }
    return value.startsWith("#") ? value.substring(1) : value;
  }

  /** 要素名。名前空間の接頭辞（svg:rect の svg:）は除く。 */
  static String tag(Element element) {
    String name = element.getTagName();
    int colon = name.indexOf(':');
    return colon < 0 ? name : name.substring(colon + 1);
  }

  /**
   * switch の候補の条件に合うか。言語は、帳票の言語の日本語だけに合わせる（作る環境で絵が変わらないように、サーバの言語の
   * 設定は見ない）。拡張機能（requiredExtensions）には、どれも対応しない。
   */
  static boolean meetsConditions(Element element) {
    if (element.hasAttribute("requiredExtensions")) {
      return false;
    }
    if (!element.hasAttribute("systemLanguage")) {
      return true;
    }
    return Arrays.stream(element.getAttribute("systemLanguage").toLowerCase(Locale.ROOT).split(","))
        .map(String::trim)
        .anyMatch(language -> language.equals("ja") || language.startsWith("ja-"));
  }

  /** 子の要素（文字や注釈を除く）。 */
  static List<Element> elements(Element parent) {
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
