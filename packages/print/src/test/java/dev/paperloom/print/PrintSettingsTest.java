package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Test;

/** 接続の設定。 */
class PrintSettingsTest {

  @Test
  void 既定は接続5秒_応答30秒_閉じるのを5秒待つ() {
    PrintSettings settings = PrintSettings.DEFAULT;
    assertEquals(Duration.ofSeconds(5), settings.connectTimeout());
    assertEquals(Duration.ofSeconds(30), settings.responseTimeout());
    assertEquals(Duration.ofSeconds(5), settings.closeWait());
    assertTrue(settings.sslContext().isEmpty());
  }

  @Test
  void 指定した値になる() throws Exception {
    SSLContext context = SSLContext.getDefault();
    PrintSettings settings =
        PrintSettings.builder()
            .connectTimeout(Duration.ofSeconds(1))
            .responseTimeout(Duration.ofMillis(250))
            .closeWait(Duration.ofSeconds(2))
            .sslContext(context)
            .build();
    assertEquals(Duration.ofSeconds(1), settings.connectTimeout());
    assertEquals(Duration.ofMillis(250), settings.responseTimeout());
    assertEquals(Duration.ofSeconds(2), settings.closeWait());
    assertEquals(context, settings.sslContext().orElseThrow());
  }

  @Test
  void ゼロ以下とnullの時間は断る() {
    PrintSettings.Builder builder = PrintSettings.builder();
    assertThrows(IllegalArgumentException.class, () -> builder.connectTimeout(Duration.ZERO));
    assertThrows(IllegalArgumentException.class, () -> builder.responseTimeout(Duration.ofSeconds(-1)));
    assertThrows(IllegalArgumentException.class, () -> builder.closeWait(null));
  }
}
