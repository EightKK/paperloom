package dev.paperloom.pdf.validation;

import dev.paperloom.pdf.json.Json;
import dev.paperloom.pdf.json.JsonObject;
import dev.paperloom.pdf.text.InvisibleCharacters;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 書体ごとの字形のある文字（npm run font-coverage が同梱の TTF から作る font-coverage.json。core の
 * font-coverage-data.ts と同じ表）。
 */
final class FontCoverage {

  private static final String RESOURCE = "font-coverage.json";
  /** 一度に知らせる文字の数の上限（core と同じ）。 */
  private static final int MAX_REPORTED_CHARACTERS = 10;

  private static final JsonObject TABLE = load();
  /** 文字の集まりの名前ごとの、範囲の開始と終わりを交互に並べた配列。 */
  private static final Map<String, int[]> RANGES = new HashMap<>();

  private FontCoverage() {}

  private static JsonObject load() {
    try (InputStream input = FontCoverage.class.getResourceAsStream(RESOURCE)) {
      if (input == null) {
        throw new IllegalStateException(RESOURCE + " がありません（npm run font-coverage で作る）");
      }
      return Json.parseObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  private static synchronized int[] rangesOf(String font) {
    String name = TABLE.object("fonts").string(font);
    return RANGES.computeIfAbsent(name, key -> decode(TABLE.object("sets").string(key)));
  }

  /** 「前の範囲からの空き.範囲の長さ−1」（36 進）の並びを、範囲の開始と終わりの配列にする。 */
  private static int[] decode(String encoded) {
    String[] tokens = encoded.split(",");
    int[] ranges = new int[tokens.length * 2];
    int previousEnd = -1;
    for (int index = 0; index < tokens.length; index++) {
      String[] parts = tokens[index].split("\\.");
      int start = previousEnd + 1 + Integer.parseInt(parts[0], 36);
      previousEnd = start + Integer.parseInt(parts[1], 36);
      ranges[index * 2] = start;
      ranges[index * 2 + 1] = previousEnd;
    }
    return ranges;
  }

  /** 書体に、その文字の字形があるか。 */
  static boolean hasGlyph(String font, int codePoint) {
    int[] ranges = rangesOf(font);
    int low = 0;
    int high = ranges.length / 2 - 1;
    while (low <= high) {
      int middle = (low + high) >>> 1;
      if (codePoint < ranges[middle * 2]) {
        high = middle - 1;
      } else if (codePoint > ranges[middle * 2 + 1]) {
        low = middle + 1;
      } else {
        return true;
      }
    }
    return false;
  }

  /**
   * 文字列のうち、書体にない文字（重複を除いた、出てきた順）。制御文字（改行・タブなど）と書式の文字
   * （ゼロ幅スペース・異体字セレクタなど）は字形を描かないので調べない（core と同じ）。
   */
  static List<String> unsupportedCharacters(String font, String text) {
    Set<String> found = new LinkedHashSet<>();
    text.codePoints()
        .filter(codePoint -> codePoint >= 0x20 && codePoint != 0x7f && !InvisibleCharacters.contains(codePoint))
        .filter(codePoint -> !hasGlyph(font, codePoint))
        .forEach(codePoint -> found.add(Character.toString(codePoint)));
    return new ArrayList<>(found);
  }

  /** 「𠮷」（U+20BB7）は書体 gothic にありません、の形の説明。 */
  static String describe(String font, List<String> characters) {
    StringBuilder text = new StringBuilder();
    for (String character : characters.subList(0, Math.min(characters.size(), MAX_REPORTED_CHARACTERS))) {
      text.append("「").append(character).append("」（U+")
          .append(String.format(Locale.ROOT, "%04X", character.codePointAt(0))).append("）");
    }
    if (characters.size() > MAX_REPORTED_CHARACTERS) {
      text.append(" ほか ").append(characters.size() - MAX_REPORTED_CHARACTERS).append(" 文字");
    }
    return text.append("は書体 ").append(font).append(" にありません").toString();
  }
}
