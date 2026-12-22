package example.businessapp.shopfloor;

import static org.assertj.core.api.Assertions.assertThat;

import example.businessapp.AppProperties;
import example.businessapp.forms.FormCatalog;
import example.businessapp.forms.PdfRenderer;
import example.businessapp.printing.PdfSender;
import example.businessapp.printing.Printers;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 製造実行システムの模擬の状態。実績を進めている最中に状態を読んでも、実績の版（revision）と中身が
 * 同じ時点のものであることを確かめる。版だけが新しいと、画面はその版の更新の知らせを「受け取り済み」として
 * 無視し、古い実績を出し続ける。
 */
class MesStoreTest {

  /** 実績を進める回数。状態を読むのと重なる場面が、何度も起きるだけの回数にする。 */
  private static final int WRITES = 3000;
  /** この回数ごとに初期状態に戻す（すべての工程が完了して、進まなくなるのを避ける）。 */
  private static final int RESET_EVERY = 40;

  @TempDir Path work;

  @Test
  void 実績を進めている最中に読んでも版と中身は同じ時点のもの() throws Exception {
    AppProperties properties = new AppProperties("../../../samples", "data", "../../../fonts", work.toString(), List.of());
    MesStore store = new MesStore(properties);
    ShopfloorController controller = new ShopfloorController(store, new MesEvents(store),
        new ShopfloorDocuments(new FormCatalog(properties), new PdfRenderer(properties)),
        new PdfSender(new Printers(properties)));
    // 版ごとの最終更新の正解は、更新の知らせ（版と最終更新の組）から作る。
    Map<Long, String> published = new ConcurrentHashMap<>();
    published.put(0L, store.current().updatedAt());
    store.subscribe(change -> published.put(change.revision(), change.updatedAt()));
    List<String> orderNos = store.current().orders().stream().map(MesData.ProductionOrder::orderNo).toList();

    AtomicBoolean finished = new AtomicBoolean();
    Thread writer = new Thread(() -> {
      for (int count = 1; count <= WRITES; count++) {
        if (count % RESET_EVERY == 0) {
          store.reset();
        } else {
          store.advance(orderNos);
        }
      }
      finished.set(true);
    });
    writer.start();
    // 読んだ状態は版と最終更新だけを残す（指図の一覧まで残すと、読んだ回数だけメモリを使う）。
    List<Seen> seen = new ArrayList<>();
    while (!finished.get()) {
      ShopfloorController.State state = controller.state();
      seen.add(new Seen(state.revision(), state.updatedAt()));
    }
    writer.join();

    assertThat(seen).isNotEmpty();
    for (Seen state : seen) {
      assertThat(state.updatedAt()).as("版 %d の最終更新", state.revision())
          .isEqualTo(published.get(state.revision()));
    }
  }

  private record Seen(long revision, String updatedAt) {}
}
