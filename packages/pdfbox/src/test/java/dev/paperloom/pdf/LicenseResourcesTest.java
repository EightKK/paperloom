package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import org.junit.jupiter.api.Test;

/**
 * JAR に入る META-INF の LICENSE と THIRD-PARTY-NOTICES.md。pom.xml の resources が
 * target/classes にこれらを写すので、クラスパスから読めれば JAR にも入る。
 */
class LicenseResourcesTest {

  /** META-INF/LICENSE は PDFBox など他の JAR にもあるので、同じ名前を全部読み、Paperloom のものを探す。 */
  private static String readAll(String name) throws IOException {
    StringBuilder all = new StringBuilder();
    Enumeration<URL> urls = LicenseResourcesTest.class.getClassLoader().getResources(name);
    while (urls.hasMoreElements()) {
      try (InputStream in = urls.nextElement().openStream()) {
        all.append(new String(in.readAllBytes(), StandardCharsets.UTF_8)).append('\n');
      }
    }
    return all.toString();
  }

  @Test
  void licenseAndThirdPartyNoticesAreInMetaInf() throws IOException {
    assertTrue(readAll("META-INF/LICENSE").contains("Paperloom contributors"));
    assertTrue(readAll("META-INF/THIRD-PARTY-NOTICES.md").contains("golang.org/x/image"));
  }
}
