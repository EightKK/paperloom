package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import org.junit.jupiter.api.Test;

/**
 * JAR に入る META-INF の LICENSE。pom.xml の resources が target/classes にこれを写すので、クラスパスから
 * 読めれば JAR にも入る。
 */
class LicenseResourcesTest {

  /** META-INF/LICENSE はほかの JAR にもあるので、同じ名前を全部読み、Paperloom のものを探す。 */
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
  void licenseIsInMetaInf() throws IOException {
    assertTrue(readAll("META-INF/LICENSE").contains("Paperloom contributors"));
  }
}
