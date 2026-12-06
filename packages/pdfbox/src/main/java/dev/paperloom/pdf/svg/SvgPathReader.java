package dev.paperloom.pdf.svg;

import java.util.regex.Matcher;

/**
 * パスのデータ（d 属性）を1つずつ読む。読めない数・旗は IllegalArgumentException にし、{@link SvgPath} が
 * 誤りの手前までの命令を描く。
 */
final class SvgPathReader {

  private final String text;
  private int position;

  SvgPathReader(String text) {
    this.text = text;
  }

  boolean hasMore() {
    skipSeparators();
    return position < text.length();
  }

  boolean atCommand() {
    skipSeparators();
    return position < text.length() && Character.isLetter(text.charAt(position)) && "eE".indexOf(text.charAt(position)) < 0;
  }

  char command() {
    return text.charAt(position++);
  }

  double number() {
    skipSeparators();
    Matcher matcher = SvgGeometry.NUMBER.matcher(text);
    if (!matcher.find(position) || matcher.start() != position) {
      throw new IllegalArgumentException("パスの数を読めません：" + text.substring(position, Math.min(position + 10, text.length())));
    }
    double value = Double.parseDouble(matcher.group());
    if (!SvgGeometry.isUsable(value)) {
      throw new IllegalArgumentException("パスの数が大きすぎます：" + matcher.group());
    }
    position = matcher.end();
    return value;
  }

  /** 弧の旗（0 か 1）。区切りなしで続けて書かれることがある。0・1 以外や、旗がないまま終わるのは誤り。 */
  boolean flag() {
    skipSeparators();
    if (position >= text.length() || (text.charAt(position) != '0' && text.charAt(position) != '1')) {
      throw new IllegalArgumentException("弧の旗を読めません");
    }
    return text.charAt(position++) == '1';
  }

  private void skipSeparators() {
    while (position < text.length() && (Character.isWhitespace(text.charAt(position)) || text.charAt(position) == ',')) {
      position++;
    }
  }
}
