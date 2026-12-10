package dev.paperloom.print;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * プリンタの送り先。URI で書く（CUPS のデバイス URI と同じ書き方）。
 *
 * <table>
 *   <caption>URI の形</caption>
 *   <tr><th>URI</th><th>送り方</th><th>省略したポート</th></tr>
 *   <tr><td>{@code ipp://ホスト/ipp/print}</td><td>IPP</td><td>631</td></tr>
 *   <tr><td>{@code ipps://ホスト/ipp/print}</td><td>IPP（TLS）</td><td>631</td></tr>
 *   <tr><td>{@code socket://ホスト}</td><td>Raw</td><td>9100</td></tr>
 *   <tr><td>{@code lpd://ホスト/キューの名前}</td><td>LPR</td><td>515</td></tr>
 * </table>
 *
 * <p>直接作るときも、{@link #parse} で読めるのと同じ形だけを受け付ける（ホストやパスに、ポート・パス・LPR の命令を
 * 混ぜて、別の送り先や命令を送らせないため）。{@link #uri()} は、いつも {@link #parse} で読み直せる。
 *
 * @param protocol 送り方
 * @param host ホスト名か IP アドレス（IPv6 は角括弧付き）
 * @param port ポート
 * @param path IPP ではプリンタのパス（{@code /ipp/print}。URI に書かれたままの形）、LPR ではキューの名前、Raw では空
 * @param secure TLS でつなぐか（ipps）
 */
public record PrinterAddress(PrintProtocol protocol, String host, int port, String path, boolean secure) {

  private static final int IPP_PORT = 631;
  private static final int RAW_PORT = 9100;
  private static final int LPR_PORT = 515;
  private static final int MAX_PORT = 65535;

  /** IPP の URI にパスがないときに使う。IPP Everywhere が決めている、プリンタの標準のパス。 */
  private static final String IPP_DEFAULT_PATH = "/ipp/print";

  /**
   * LPR のキューの名前に使える文字。キューの名前は LPR の命令の行にそのまま書くので、空白や改行で命令を
   * 変えられないよう、記号を絞る。
   */
  private static final Pattern LPR_QUEUE = Pattern.compile("[A-Za-z0-9._-]{1,64}");

  /** 誤りの説明に書く URI の長さの上限（文字数）。 */
  private static final int MAX_SHOWN_URI_LENGTH = 200;

  /** 誤りの説明で、ユーザ情報の代わりに書く文字列。 */
  private static final String HIDDEN_USER_INFO = "***";

  /**
   * URI を読む。
   *
   * @throws IllegalArgumentException URI の形が誤っている（知らない送り方、ホストがない、LPR のキューがない、
   *     ユーザ情報・クエリ・フラグメントが付いている、など）
   */
  public static PrinterAddress parse(String uri) {
    URI parsed = toUri(uri);
    if (parsed.getScheme() == null || parsed.getHost() == null) {
      throw invalid(uri, "「ipp://ホスト/ipp/print」のように、送り方とホストを書いてください");
    }
    if (parsed.getRawUserInfo() != null) {
      throw invalid(uri, "ユーザ情報（ユーザ名やパスワード）は書けません。認証には対応していません");
    }
    if (parsed.getRawQuery() != null || parsed.getRawFragment() != null) {
      throw invalid(uri, "クエリ・フラグメントは書けません");
    }
    String rawPath = parsed.getRawPath() == null ? "" : parsed.getRawPath();
    return switch (parsed.getScheme().toLowerCase(Locale.ROOT)) {
      case "ipp" -> ipp(parsed, rawPath, false);
      case "ipps" -> ipp(parsed, rawPath, true);
      case "socket" -> raw(uri, parsed, rawPath);
      case "lpd" -> lpr(uri, parsed);
      default -> throw invalid(uri, "送り方は ipp・ipps・socket・lpd のどれかです");
    };
  }

  private static URI toUri(String uri) {
    if (uri == null) {
      throw new IllegalArgumentException("プリンタの URI がありません");
    }
    try {
      return new URI(uri.trim());
    } catch (URISyntaxException error) {
      throw invalid(uri, error.getReason());
    }
  }

  private static PrinterAddress ipp(URI parsed, String rawPath, boolean secure) {
    String path = rawPath.isEmpty() ? IPP_DEFAULT_PATH : rawPath;
    return new PrinterAddress(PrintProtocol.IPP, parsed.getHost(), port(parsed, IPP_PORT), path, secure);
  }

  private static PrinterAddress raw(String uri, URI parsed, String rawPath) {
    if (!rawPath.isEmpty() && !rawPath.equals("/")) {
      throw invalid(uri, "socket にはパスを書けません");
    }
    return new PrinterAddress(PrintProtocol.RAW, parsed.getHost(), port(parsed, RAW_PORT), "", false);
  }

  private static PrinterAddress lpr(String uri, URI parsed) {
    String decoded = parsed.getPath() == null ? "" : parsed.getPath();
    String queue = decoded.startsWith("/") ? decoded.substring(1) : decoded;
    if (!isLprQueue(queue)) {
      throw invalid(uri, "lpd には「lpd://ホスト/キューの名前」のようにキューの名前（英数字と . _ -）を書いてください");
    }
    return new PrinterAddress(PrintProtocol.LPR, parsed.getHost(), port(parsed, LPR_PORT), queue, false);
  }

  private static int port(URI parsed, int defaultPort) {
    return parsed.getPort() < 0 ? defaultPort : parsed.getPort();
  }

  private static IllegalArgumentException invalid(String uri, String reason) {
    return new IllegalArgumentException("プリンタの URI が誤っています：" + shown(uri) + "（" + reason + "）");
  }

  /**
   * 誤りの説明に書く形の URI。説明はログに書かれるので、ユーザ情報（パスワードかもしれない）は伏せ、制御文字は空白に
   * 替え、長い入力は切り詰める。
   */
  private static String shown(String uri) {
    String text = uri.strip();
    // ユーザ情報は、// の後ろから、ホストの終わり（/ ? #）までの最後の @ の前。// がなければ、全体の最後の @ の前を伏せる。
    int slashes = text.indexOf("//");
    int authorityStart = slashes < 0 ? 0 : slashes + 2;
    int authorityEnd = authorityStart;
    while (authorityEnd < text.length() && (slashes < 0 || "/?#".indexOf(text.charAt(authorityEnd)) < 0)) {
      authorityEnd++;
    }
    int at = text.lastIndexOf('@', authorityEnd - 1);
    if (at >= authorityStart) {
      text = text.substring(0, authorityStart) + HIDDEN_USER_INFO + text.substring(at);
    }
    String cleaned = text.codePoints()
        .limit(MAX_SHOWN_URI_LENGTH)
        .map(codePoint -> Character.isISOControl(codePoint) ? ' ' : codePoint)
        .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
        .toString();
    return text.codePointCount(0, text.length()) > MAX_SHOWN_URI_LENGTH ? cleaned + "…" : cleaned;
  }

  /**
   * @throws IllegalArgumentException {@link #parse} で読めない形（ホストがホスト名・IP アドレスでない、LPR のキューの
   *     名前・IPP のパスの誤り、Raw にパスがある、IPP でないのに TLS、ポートの誤り）
   */
  public PrinterAddress {
    if (protocol == null || host == null || host.isEmpty() || path == null) {
      throw new IllegalArgumentException("プリンタの送り先に、送り方・ホスト・パスが要ります");
    }
    if (port < 1 || port > MAX_PORT) {
      throw new IllegalArgumentException("ポートは 1〜" + MAX_PORT + " です：" + port);
    }
    if (secure && protocol != PrintProtocol.IPP) {
      throw new IllegalArgumentException("TLS でつなげるのは IPP だけです");
    }
    // 値には改行などが入りうるので、例外のメッセージには書かない（ログに書かれるため）。
    if (!isHost(host)) {
      throw new IllegalArgumentException("ホストは、ホスト名か IP アドレス（IPv6 は角括弧付き）で書いてください");
    }
    boolean validPath = switch (protocol) {
      case IPP -> isIppPath(path);
      case RAW -> path.isEmpty();
      case LPR -> isLprQueue(path);
    };
    if (!validPath) {
      throw new IllegalArgumentException(switch (protocol) {
        case IPP -> "IPP のパスは / で始め、空白・制御文字・クエリ・フラグメントを含めないでください";
        case RAW -> "Raw の送り先にはパスがありません";
        case LPR -> "LPR のキューの名前は、英数字と . _ - の 64 文字までです（. と .. だけの名前は使えません）";
      });
    }
  }

  /**
   * URI のホスト（parse が {@link URI#getHost()} で取り出す形）か。URI に組み立てて読み直し、ホストとして同じ文字列が
   * 取り出せることで確かめる。ホストに : / ? # @ や空白・制御文字が入っていれば、ホストの外へはみ出すか URI として
   * 読めないので、ここで断られる。
   */
  private static boolean isHost(String host) {
    try {
      URI uri = new URI("socket://" + host + "/");
      return host.equals(uri.getHost()) && uri.getRawUserInfo() == null && uri.getPort() < 0;
    } catch (URISyntaxException error) {
      return false;
    }
  }

  /** IPP のパス（parse が {@link URI#getRawPath()} で取り出す形）か。/ で始まり、URI のパスとして読み直せる。 */
  private static boolean isIppPath(String path) {
    if (!path.startsWith("/")) {
      return false;
    }
    try {
      URI uri = new URI("ipp://h" + path);
      return path.equals(uri.getRawPath()) && uri.getRawQuery() == null && uri.getRawFragment() == null;
    } catch (URISyntaxException error) {
      return false;
    }
  }

  /** LPR のキューの名前か。. と .. は、LPD がディレクトリの名前と取り違えるおそれがあるので使わせない。 */
  private static boolean isLprQueue(String queue) {
    return LPR_QUEUE.matcher(queue).matches() && !queue.equals(".") && !queue.equals("..");
  }

  /** ポートを省略しない形の URI。記録やログに書く。 */
  public String uri() {
    String authority = host + ":" + port;
    return switch (protocol) {
      case IPP -> (secure ? "ipps://" : "ipp://") + authority + path;
      case RAW -> "socket://" + authority;
      case LPR -> "lpd://" + authority + "/" + path;
    };
  }

  @Override
  public String toString() {
    return uri();
  }
}
