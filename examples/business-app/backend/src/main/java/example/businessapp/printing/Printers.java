package example.businessapp.printing;

import dev.paperloom.print.NetworkPrinter;
import example.businessapp.AppProperties;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.springframework.stereotype.Component;

/**
 * 設定（business-app.printers.名前=URI）に書いたプリンタ。起動したときに、名前ごとに1台ずつ用意する。
 *
 * <p>送り先は、いつも設定に書いた<strong>名前</strong>で選ぶ。要求・帳票定義・印字データから URI を受け取ることはしない。
 * URI を外から渡せると、サーバに社内のほかの機器（データベース・管理画面など）へ接続させ、任意のバイト列を
 * 送らせることができてしまうため（ADR 0007、開発標準の「セキュリティ」）。本番では、名前と URI の組をプリンタの
 * マスタ（データベースの表）に持ち、マスタを変えられる人だけが送り先を足せるようにする。
 *
 * <p>URI の形が誤っていたら、起動を止める。動き出してから最初に印刷したときに分かるのでは遅く、誤りに気づくのが
 * 現場で紙が出なかったときになるため。
 */
@Component
public class Printers {

  private static final String PROPERTY_PREFIX = "business-app.printers.";

  /** 名前の順（AppProperties#printers の順）。 */
  private final Map<String, NetworkPrinter> printers;

  /**
   * @throws IllegalStateException URI の形が誤っている（ライブラリの説明と、設定の名前を入れる）
   */
  public Printers(AppProperties properties) {
    Map<String, NetworkPrinter> created = new LinkedHashMap<>();
    properties.printers().forEach((name, uri) -> created.put(name, create(name, uri)));
    this.printers = Collections.unmodifiableMap(created);
  }

  private static NetworkPrinter create(String name, String uri) {
    try {
      // NetworkPrinter.of はここでは通信しない。電源の入っていないプリンタがあっても、サーバは起動できる。
      return NetworkPrinter.of(uri);
    } catch (IllegalArgumentException error) {
      throw new IllegalStateException(
          "設定 " + PROPERTY_PREFIX + name + " のプリンタを使えません：" + error.getMessage(), error);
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
      throw new NoSuchElementException("プリンタ " + name + " は設定されていません（" + PROPERTY_PREFIX + "名前=URI で設定します）");
    }
    return printer;
  }
}
