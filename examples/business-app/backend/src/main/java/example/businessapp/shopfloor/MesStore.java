package example.businessapp.shopfloor;

import example.businessapp.AppProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 製造実行システム（MES）の模擬。製造指図と実績をメモリに持ち、変わったら知らせる。
 * 実際の業務では、ここが製造実行システムの表（または API）になる。
 *
 * <p>最初の状態は data/mes/orders.json。実績は「進める」操作と、模擬を動かしている間の一定の間隔で進む。
 */
@Component
public class MesStore {

  /** 実績が変わったときの知らせ。 */
  public record Change(long revision, String updatedAt) {}

  /**
   * ある時点の状態。版（revision）と実績（data）と模擬の動作（simulating）を1つにまとめて差し替える。
   * 別々に持つと、読む側が新しい版と古い実績の組を受け取ることがあり、画面はその版の更新の知らせを
   * 「受け取り済み」として無視して、古い実績を出し続けてしまう。
   */
  public record Snapshot(long revision, MesData data, boolean simulating) {

    Change change() {
      return new Change(revision, data.updatedAt());
    }
  }

  private final Path source;
  private final List<Consumer<Change>> listeners = new CopyOnWriteArrayList<>();
  private volatile Snapshot snapshot;

  public MesStore(AppProperties properties) {
    this.source = properties.dataDir().resolve("mes/orders.json");
    this.snapshot = new Snapshot(0, read(), false);
  }

  private MesData read() {
    try {
      return MesData.load(source);
    } catch (IOException error) {
      throw new UncheckedIOException("製造実行システムのデータを読めません: " + source, error);
    }
  }

  /** 今の状態。版・実績・模擬の動作は、同じ時点のもの。1回の応答の中では、これを1回だけ読んで使う。 */
  public Snapshot snapshot() {
    return snapshot;
  }

  /** 今の実績。版も要るときは {@link #snapshot()} を使う。 */
  public MesData current() {
    return snapshot.data();
  }

  /** 模擬を動かす・止める。動かしている間は、生産中の指図を一定の間隔で進める。 */
  public void simulate(boolean enabled) {
    update(data -> data, enabled);
  }

  /** 指定した指図の実績を1回分進める。 */
  public void advance(Collection<String> orderNos) {
    update(data -> MesSimulator.advanceOrders(data, orderNos), null);
  }

  /** 最初の状態に戻す。 */
  public void reset() {
    MesData initial = read();
    update(data -> initial, null);
  }

  /**
   * 状態を次の版に差し替えて知らせる。実績が変わらず、模擬の動作も変わらなければ、版を上げずに知らせもしない。
   * 知らせは差し替えの外で送る（受け取る側が画面への送信で待っても、他の操作を止めないため）。
   *
   * @param simulating 模擬の動作。null なら今のまま
   */
  private void update(UnaryOperator<MesData> step, Boolean simulating) {
    Snapshot next;
    synchronized (this) {
      Snapshot previous = snapshot;
      MesData data = step.apply(previous.data());
      boolean nextSimulating = simulating == null ? previous.simulating() : simulating;
      if (data == previous.data() && simulating == null) {
        return;
      }
      next = new Snapshot(previous.revision() + 1, data, nextSimulating);
      snapshot = next;
    }
    Change change = next.change();
    listeners.forEach(listener -> listener.accept(change));
  }

  /** 模擬を動かしている間、生産中の指図を進める。 */
  @Scheduled(fixedDelayString = "${business-app.simulation-interval-ms:2500}")
  void tick() {
    Snapshot current = snapshot;
    if (!current.simulating()) {
      return;
    }
    MesData mes = current.data();
    advance(mes.orders().stream()
        .filter(order -> "RUNNING".equals(ShopfloorFormData.orderStatusOf(mes, order)))
        .map(MesData.ProductionOrder::orderNo)
        .toList());
  }

  /** 実績が変わったときに呼ぶ関数を登録する。登録を外す関数を返す。 */
  public Runnable subscribe(Consumer<Change> listener) {
    listeners.add(listener);
    return () -> listeners.remove(listener);
  }
}
