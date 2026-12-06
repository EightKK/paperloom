package example.businessapp.forms;

import dev.paperloom.pdf.PaperloomPdf;
import dev.paperloom.pdf.text.FontLibrary;
import example.businessapp.AppProperties;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * サーバで PDF を作るもの。帳票定義の画像は、画面と同じ帳票の置き場から読む。
 * 書体は最初に PDF を作るときに読み込む（書体がなくても、画面の表示と API は動くようにするため）。
 *
 * <p>PDFBox が書体を読むたびに出す警告（Format 14 cmap table …。PDF には影響しない）は、
 * application.properties の logging.level で抑える。
 */
@Component
public class PdfRenderer implements Supplier<PaperloomPdf> {

  private final AppProperties properties;
  private volatile PaperloomPdf renderer;

  public PdfRenderer(AppProperties properties) {
    this.properties = properties;
  }

  /** サーバで PDF を作れないときの理由（書体が足りないなど）。作れるなら空。 */
  public Optional<String> unavailableReason() {
    if (renderer != null) {
      return Optional.empty();
    }
    List<String> missing = FontFiles.missing(properties.fontsDir());
    return missing.isEmpty()
        ? Optional.empty()
        : Optional.of(FontFiles.describeMissing(properties.fontsDir(), missing));
  }

  /**
   * @throws PdfUnavailableException 書体が足りないとき
   */
  @Override
  public PaperloomPdf get() {
    PaperloomPdf current = renderer;
    if (current != null) {
      return current;
    }
    synchronized (this) {
      if (renderer == null) {
        // 書体が足りないうちは作らず、作れなかったことも覚えない。足りないまま作って覚えると、あとから
        // 書体をそろえても、サーバを起動し直すまで足りない書体のまま（帳票によっては作れないまま）になるため。
        Optional<String> reason = unavailableReason();
        if (reason.isPresent()) {
          throw new PdfUnavailableException(reason.get());
        }
        renderer = PaperloomPdf.builder()
            .fonts(FontLibrary.fromDirectory(properties.fontsDir()))
            .assetDirectory(properties.formsDir())
            .build();
      }
      return renderer;
    }
  }

  /** サーバで PDF を作れないとき（書体がないなど）。 */
  public static final class PdfUnavailableException extends RuntimeException {
    public PdfUnavailableException(String message) {
      super(message);
    }
  }
}
