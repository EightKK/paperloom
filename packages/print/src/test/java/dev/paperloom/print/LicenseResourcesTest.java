package dev.paperloom.print;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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

  /**
   * 写しがモジュールの LICENSE と同じ中身か。差分のビルド（clean なし）では古い写しが target/classes に残り、上の
   * テストだけでは気づけない。少なくとも、許諾の文を変えたのに写しが古いままのときは失敗させる。
   */
  @Test
  void licenseInMetaInfIsTheModuleLicense() throws IOException {
    // Surefire はモジュールのフォルダを basedir として渡す。
    Path module = Path.of(System.getProperty("basedir", ".")).resolve("LICENSE");
    byte[] expected = Files.readAllBytes(module);
    // 同じ名前はほかの JAR（Surefire など）にもあるので、このモジュールのクラスと同じ場所の写しを読む。
    URI classes = URI.create(PrintSettings.class.getProtectionDomain().getCodeSource().getLocation().toString());
    URL copy = classes.resolve("META-INF/LICENSE").toURL();
    try (InputStream in = copy.openStream()) {
      assertArrayEquals(expected, in.readAllBytes(), copy.toString());
    }
  }
}
