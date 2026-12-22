package example.businessapp.printing;

import dev.paperloom.print.NetworkPrinter;
import example.businessapp.AppProperties;
import example.businessapp.AppProperties.PrinterSetting;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/**
 * 設定（business-app.printers[番号].name と .uri）に書いたプリンタ。起動したときに、名前ごとに1台ずつ用意する。
 *
 * <p>送り先は、いつも設定に書いた<strong>名前</strong>で選ぶ。要求・帳票定義・印字データから URI を受け取ることはしない。
 * URI を外から渡せると、サーバに社内のほかの機器（データベース・管理画面など）へ接続させ、任意のバイト列を
 * 送らせることができてしまうため（ADR 0007、開発標準の「セキュリティ」）。本番では、名前と URI の組をプリンタの
 * マスタ（データベースの表）に持ち、マスタを変えられる人だけが送り先を足せるようにする。
 *
 * <p>名前か URI に誤りがあれば、起動を止める。動き出してから最初に印刷したときに分かるのでは遅く、誤りに気づくのが
 * 現場で紙が出なかったときになるため。名前は書いたとおりに比べる（label と LABEL は別のプリンタ）。同じ名前が2つ
 * あると、どちらへ送るのかが設定を読む順で決まってしまうので、起動を止める。
 */
@Component
public class Printers {

  private static final String PROPERTY = "business-app.printers";

  /** 名前の長さの上限（文字数）。画面の選択肢と結果の文に、そのまま出すため。 */
  static final int MAX_NAME_LENGTH = 64;

  /**
   * 名前の順。画面の選択肢と API の一覧が、設定を書いた順に左右されず、いつも同じ順になるようにするため。
   */
  private final Map<String, NetworkPrinter> printers;

  /**
   * @throws IllegalStateException 名前か URI に誤りがある（設定の番号と、URI の誤りならライブラリの説明を入れる）
   */
  public Printers(AppProperties properties) {
    Map<String, NetworkPrinter> created = new TreeMap<>();
    Map<String, Integer> indexOfName = new HashMap<>();
    List<PrinterSetting> settings = properties.printers();
    for (int index = 0; index < settings.size(); index++) {
      PrinterSetting setting = settings.get(index);
      String name = checkName(index, setting == null ? null : setting.name());
      Integer previous = indexOfName.putIfAbsent(name, index);
      if (previous != null) {
        throw new IllegalStateException("設定 " + property(index, "name") + " のプリンタの名前「" + name + "」は、"
            + property(previous, "name") + " と同じです。名前は1台ずつ別にしてください");
      }
      created.put(name, create(index, setting.uri()));
    }
    this.printers = Collections.unmodifiableMap(created);
  }

  private static String property(int index, String field) {
    return PROPERTY + "[" + index + "]." + field;
  }

  private static String checkName(int index, String name) {
    String where = "設定 " + property(index, "name") + " ";
    if (name == null || name.isBlank()) {
      throw new IllegalStateException(where + "にプリンタの名前がありません");
    }
    // 前後の空白や制御文字は、画面では見分けられず、API で名前を指定しても一致しない原因になるため断る。
    if (!name.equals(name.strip()) || name.codePoints().anyMatch(Character::isISOControl)) {
      throw new IllegalStateException(where + "のプリンタの名前に、前後の空白か制御文字があります");
    }
    // 状態の API（/api/printers/{名前}/status）は名前を URL のパスで受け取る。サーバ（Tomcat）はパスの中の / と \ を、
    // %2F のように書いても断るので、この名前では状態を読めない。
    if (name.contains("/") || name.contains("\\")) {
      throw new IllegalStateException(where + "のプリンタの名前に / か \\ があります（使えません）");
    }
    if (name.codePointCount(0, name.length()) > MAX_NAME_LENGTH) {
      throw new IllegalStateException(where + "のプリンタの名前が長すぎます（" + MAX_NAME_LENGTH + " 文字まで）");
    }
    return name;
  }

  private static NetworkPrinter create(int index, String uri) {
    if (uri == null || uri.isBlank()) {
      throw new IllegalStateException("設定 " + property(index, "uri") + " にプリンタの URI がありません");
    }
    try {
      // NetworkPrinter.of はここでは通信しない。電源の入っていないプリンタがあっても、サーバは起動できる。
      return NetworkPrinter.of(uri);
    } catch (IllegalArgumentException error) {
      throw new IllegalStateException(
          "設定 " + property(index, "uri") + " のプリンタを使えません：" + error.getMessage(), error);
    }
  }

  /** 設定したプリンタの名前（名前の順）。 */
  public List<String> names() {
    return List.copyOf(printers.keySet());
  }

  /**
   * 名前で選んだプリンタ。
   *
   * @throws NoSuchElementException その名前のプリンタを設定していない（API では 404）
   */
  public NetworkPrinter get(String name) {
    NetworkPrinter printer = printers.get(name);
    if (printer == null) {
      throw new NoSuchElementException("プリンタ " + name + " は設定されていません（" + PROPERTY + "[番号].name と .uri で設定します）");
    }
    return printer;
  }
}
