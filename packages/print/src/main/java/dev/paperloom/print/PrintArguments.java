package dev.paperloom.print;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * コマンドライン（{@link PrintCommand}）の引数を読んだもの。
 *
 * @param address プリンタの送り先
 * @param file 送るファイル（--status のときは null）
 * @param format 文書の形式（MIME タイプ。--status のときは null）
 * @param options 印刷の指定
 * @param settings 接続の設定
 * @param status 状態の確認だけをするか
 */
record PrintArguments(
    PrinterAddress address, Path file, String format, PrintOptions options, PrintSettings settings, boolean status) {

  static final String USAGE =
      "使い方: PrintCommand プリンタのURI ファイル [--format MIME] [--copies 部数]"
          + " [--sides one-sided|two-sided-long-edge|two-sided-short-edge] [--color auto|color|monochrome]"
          + " [--scaling none|fit|auto] [--media 用紙の名前] [--media-size 幅x高さ(mm)] [--media-source 給紙口]"
          + " [--job-name 名前] [--user-name 名前] [--strict] [--connect-timeout 秒] [--response-timeout 秒]\n"
          + "       PrintCommand プリンタのURI --status\n"
          + "プリンタのURIの例: ipp://192.168.1.20/ipp/print  socket://192.168.1.20  lpd://192.168.1.20/キュー名";

  private static final String PDF_EXTENSION = ".pdf";
  private static final double MILLIS_PER_SECOND = 1000;
  private static final String OPTION_PREFIX = "--";

  /** 値を取らない指定。 */
  private static final Set<String> FLAGS = Set.of("--status", "--strict");

  /** 値を取る指定。 */
  private static final Set<String> VALUED = Set.of(
      "--format", "--copies", "--sides", "--color", "--scaling", "--media", "--media-size", "--media-source",
      "--job-name", "--user-name", "--connect-timeout", "--response-timeout");

  /** --status と一緒に書ける指定（接続の設定）。ほかは印刷の指定なので、書いても使われない。 */
  private static final Set<String> STATUS_OPTIONS = Set.of("--status", "--connect-timeout", "--response-timeout");

  /**
   * 引数を読む。
   *
   * @throws IllegalArgumentException 使い方の誤り（知らない指定、値の誤り、URI の誤り、引数の数の誤り）。
   *     メッセージは利用者に見せられる
   */
  static PrintArguments parse(String[] arguments) {
    Reader reader = new Reader();
    for (int index = 0; index < arguments.length; index++) {
      index = reader.read(arguments, index);
    }
    return reader.finish();
  }

  /** 引数を前から1つずつ読む。 */
  private static final class Reader {

    private final List<String> positional = new ArrayList<>();
    private final PrintOptions.Builder options = PrintOptions.builder();
    private final PrintSettings.Builder settings = PrintSettings.builder();
    /** 書かれた指定の名前（書いた順）。同じ指定を2度書くと、どちらが使われるか分からないので断る。 */
    private final Set<String> named = new LinkedHashSet<>();
    private String format;
    private boolean status;

    /** @return 読み終えた最後の引数の位置（値を取る指定は、値の位置） */
    int read(String[] arguments, int index) {
      String name = arguments[index];
      if (!name.startsWith(OPTION_PREFIX)) {
        positional.add(name);
        return index;
      }
      // 値を読む前に名前を確かめる。最後に書いた知らない指定を「値が要る」と伝えないため。
      if (!FLAGS.contains(name) && !VALUED.contains(name)) {
        throw new IllegalArgumentException("知らない指定です：" + name);
      }
      if (!named.add(name)) {
        throw new IllegalArgumentException("同じ指定を2度書いています：" + name);
      }
      switch (name) {
        case "--status" -> status = true;
        case "--strict" -> options.strict(true);
        default -> {
          return readWithValue(name, value(arguments, index), index + 1);
        }
      }
      return index;
    }

    private int readWithValue(String name, String value, int valueIndex) {
      switch (name) {
        case "--format" -> format = value;
        case "--copies" -> options.copies(integer(name, value));
        case "--sides" -> options.sides(keyword(name, value, PrintOptions.Sides.values(), PrintOptions.Sides::keyword));
        case "--color" ->
            options.colorMode(keyword(name, value, PrintOptions.ColorMode.values(), PrintOptions.ColorMode::keyword));
        case "--scaling" ->
            options.scaling(keyword(name, value, PrintOptions.Scaling.values(), PrintOptions.Scaling::keyword));
        case "--media" -> options.mediaName(value);
        case "--media-size" -> mediaSize(value);
        case "--media-source" -> options.mediaSource(value);
        case "--job-name" -> options.jobName(value);
        case "--user-name" -> options.userName(value);
        case "--connect-timeout" -> settings.connectTimeout(seconds(name, value));
        case "--response-timeout" -> settings.responseTimeout(seconds(name, value));
        default -> throw new IllegalArgumentException("知らない指定です：" + name);
      }
      return valueIndex;
    }

    PrintArguments finish() {
      if (status) {
        List<String> ignored = named.stream().filter(name -> !STATUS_OPTIONS.contains(name)).toList();
        if (!ignored.isEmpty()) {
          throw new IllegalArgumentException("--status には、待ち時間（--connect-timeout・--response-timeout）のほかの指定を"
              + "書けません：" + String.join(" ", ignored));
        }
      }
      int expected = status ? 1 : 2;
      if (positional.size() != expected) {
        throw new IllegalArgumentException(
            status ? "--status にはプリンタのURIだけを書いてください" : "プリンタのURIと、送るファイルを書いてください");
      }
      PrinterAddress address = PrinterAddress.parse(positional.get(0));
      PrintSettings built = settings.build();
      if (status) {
        return new PrintArguments(address, null, null, PrintOptions.DEFAULT, built, true);
      }
      Path file = Path.of(positional.get(1));
      return new PrintArguments(address, file, format != null ? format : formatOf(file), options.build(), built, false);
    }

    private void mediaSize(String value) {
      String[] sides = value.split("x", -1);
      if (sides.length != 2) {
        throw new IllegalArgumentException("--media-size は「210x297」のように、幅x高さ（mm）で書いてください：" + value);
      }
      options.mediaSizeMm(number("--media-size", sides[0]), number("--media-size", sides[1]));
    }
  }

  private static String value(String[] arguments, int index) {
    if (index + 1 >= arguments.length) {
      throw new IllegalArgumentException(arguments[index] + " には値が要ります");
    }
    String value = arguments[index + 1];
    // 値を書き忘れて次の指定が続いたとき、その指定を値として黙って使わない。
    if (value.startsWith(OPTION_PREFIX)) {
      throw new IllegalArgumentException(arguments[index] + " には値が要ります（" + value + " を値としては読みません）");
    }
    return value;
  }

  /** 拡張子から形式を決める。PDF 以外は、プリンタに判断を任せる。 */
  private static String formatOf(Path file) {
    // ルート（/ や C:\）にはファイル名がない。パスの全体で見て、通常のファイルでないことは読むときに断る。
    String name = file.toString().toLowerCase(Locale.ROOT);
    return name.endsWith(PDF_EXTENSION) ? PrintDocument.FORMAT_PDF : PrintDocument.FORMAT_RAW;
  }

  private static int integer(String name, String value) {
    try {
      return Integer.parseInt(value);
    } catch (NumberFormatException error) {
      throw new IllegalArgumentException(name + " は整数で書いてください：" + value);
    }
  }

  private static double number(String name, String value) {
    try {
      return Double.parseDouble(value);
    } catch (NumberFormatException error) {
      throw new IllegalArgumentException(name + " は数値で書いてください：" + value);
    }
  }

  /** 秒数。ライブラリは長すぎる待ち時間を上限に切り詰めるが、コマンドラインでは書き誤りとみなして断る。 */
  private static Duration seconds(String name, String value) {
    double seconds = number(name, value);
    if (!Double.isFinite(seconds)) {
      throw new IllegalArgumentException(name + " は秒数で書いてください：" + value);
    }
    if (seconds > PrintSettings.MAX_TIMEOUT.toSeconds()) {
      throw new IllegalArgumentException(
          name + " は " + PrintSettings.MAX_TIMEOUT.toSeconds() + " 秒（約 10 年）までです：" + value);
    }
    return Duration.ofMillis(Math.round(seconds * MILLIS_PER_SECOND));
  }

  private static <T> T keyword(String name, String value, T[] candidates, Function<T, String> keywordOf) {
    List<String> keywords = new ArrayList<>();
    for (T candidate : candidates) {
      if (keywordOf.apply(candidate).equals(value)) {
        return candidate;
      }
      keywords.add(keywordOf.apply(candidate));
    }
    throw new IllegalArgumentException(name + " は " + String.join("・", keywords) + " のどれかで書いてください：" + value);
  }
}
