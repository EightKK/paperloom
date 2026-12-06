package example.businessapp.shopfloor;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 実績の更新を、開いている画面とモニタに配信する（Server-Sent Events）。
 * 別の PC のモニタにも届く。画面は知らせを受けたら、印字データを取り直して描き直す。
 */
@Component
public class MesEvents {

  /** 接続を保つための空の知らせの間隔。プロキシに切られないようにする。 */
  private static final long KEEP_ALIVE_MS = 20_000;

  private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
  private final MesStore store;

  public MesEvents(MesStore store) {
    this.store = store;
    store.subscribe(this::send);
  }

  /** 新しい接続。つないだ直後に、今の版を知らせる。 */
  public SseEmitter open() {
    SseEmitter emitter = new SseEmitter(0L);
    emitters.add(emitter);
    emitter.onCompletion(() -> emitters.remove(emitter));
    emitter.onTimeout(() -> emitters.remove(emitter));
    emitter.onError(error -> emitters.remove(emitter));
    sendTo(emitter, store.snapshot().change());
    return emitter;
  }

  private void send(MesStore.Change change) {
    emitters.forEach(emitter -> sendTo(emitter, change));
  }

  private void sendTo(SseEmitter emitter, MesStore.Change change) {
    try {
      emitter.send(SseEmitter.event().name("mes").data(change));
    } catch (IOException | IllegalStateException error) {
      emitters.remove(emitter);
    }
  }

  @Scheduled(fixedRate = KEEP_ALIVE_MS)
  void keepAlive() {
    for (SseEmitter emitter : emitters) {
      try {
        emitter.send(SseEmitter.event().comment("keep-alive"));
      } catch (IOException | IllegalStateException error) {
        emitters.remove(emitter);
      }
    }
  }
}
