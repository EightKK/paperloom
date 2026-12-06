package example.businessapp.web;

import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** PDF の応答。ブラウザの中で開く（inline）。保存するときのファイル名も付ける。 */
public final class Pdfs {

  private Pdfs() {}

  public static ResponseEntity<byte[]> inline(byte[] pdf, String fileName) {
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_PDF)
        .header(HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.inline().filename(fileName, StandardCharsets.UTF_8).build().toString())
        .body(pdf);
  }
}
