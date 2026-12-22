package dev.paperloom.pdf.text;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 帳票の書体（font のキー）と TTF の対応。フォントのデータ（バイト列）だけを持ち、
 * 読み込み（解析）は描画のたびに FontSession が行う。複数のスレッドから同時に使ってよい。
 *
 * <p>ファイル名は Google Fonts の配布物と同じにする（例：BIZUDGothic-Regular.ttf）。
 */
public final class FontLibrary {

  /**
   * 帳票定義の font のキーと、Google Fonts のファイル名の前半（帳票定義の書体の順）。書体のファイル名はここにだけ書き、
   * Java のアプリは {@link #fileNames()} を使う。Java を読めないスクリプト（書体の取得・開発用の起動・字形の表の生成）は
   * 同じ名前を写しているので、test/consistency/font-files.test.ts が写しとの一致を確かめる。
   */
  private static final List<Map.Entry<String, String>> FILE_STEMS =
      List.of(
          Map.entry("gothic", "BIZUDGothic"),
          Map.entry("mincho", "BIZUDMincho"),
          Map.entry("pgothic", "BIZUDPGothic"),
          Map.entry("pmincho", "BIZUDPMincho"),
          Map.entry("oldmincho", "ZenOldMincho"),
          Map.entry("rounded", "ZenMaruGothic"));

  private final Map<String, byte[]> faces;
  private final List<byte[]> fallbacks;

  private FontLibrary(Map<String, byte[]> faces, List<byte[]> fallbacks) {
    this.faces = Map.copyOf(faces);
    this.fallbacks = List.copyOf(fallbacks);
  }

  /**
   * フォルダの TTF を読み込む。6書体の Regular と Bold のうち、見つかったものを使う。
   * 見つからない書体を帳票が使うと、描画のときに例外になる。
   */
  public static FontLibrary fromDirectory(Path directory) {
    Map<String, byte[]> faces = new HashMap<>();
    for (Map.Entry<String, String> entry : FILE_STEMS) {
      for (boolean bold : new boolean[] {false, true}) {
        Path file = directory.resolve(fileNameOf(entry.getValue(), bold));
        if (Files.isRegularFile(file)) {
          faces.put(keyOf(entry.getKey(), bold), readAll(file));
        }
      }
    }
    return new FontLibrary(faces, List.of());
  }

  /**
   * クラスパスの TTF を読み込む（Spring Boot の resources に置く場合）。
   *
   * @param prefix フォントを置いたフォルダ（例："fonts/"）
   */
  public static FontLibrary fromClasspath(String prefix) {
    Map<String, byte[]> faces = new HashMap<>();
    ClassLoader loader = FontLibrary.class.getClassLoader();
    for (Map.Entry<String, String> entry : FILE_STEMS) {
      for (boolean bold : new boolean[] {false, true}) {
        String name = prefix + fileNameOf(entry.getValue(), bold);
        try (InputStream input = loader.getResourceAsStream(name)) {
          if (input != null) {
            faces.put(keyOf(entry.getKey(), bold), input.readAllBytes());
          }
        } catch (IOException error) {
          throw new UncheckedIOException("フォントを読み込めません: " + name, error);
        }
      }
    }
    return new FontLibrary(faces, List.of());
  }

  /** 明朝の系統の書体。書体にない文字を他の書体で描くとき、同じ系統から先に探す。 */
  private static final List<String> SERIF_KEYS = List.of("mincho", "pmincho", "oldmincho");

  /** ゴシックの系統の書体。 */
  private static final List<String> SANS_KEYS = List.of("gothic", "pgothic", "rounded");

  /**
   * 帳票の書体にない文字（記号など）を描くためのフォントを足す。足した順に探す。
   * 足したフォントにもない文字は、読み込んだ他の書体（同じ系統の書体が先）から探す。
   */
  public FontLibrary withFallback(Path ttf) {
    return withFallback(readAll(ttf));
  }

  /** {@link #withFallback(Path)} と同じ。クラスパスなどから読んだ TTF のバイト列を渡す。 */
  public FontLibrary withFallback(byte[] ttf) {
    List<byte[]> added = new ArrayList<>(fallbacks);
    added.add(ttf.clone());
    return new FontLibrary(faces, added);
  }

  /**
   * 帳票の6書体の TTF のファイル名（12 個。書体ごとに Regular・Bold の順。例：BIZUDGothic-Regular.ttf）。
   * {@link #fromDirectory} と {@link #fromClasspath} はこの名前のファイルを読む。書体のファイルがそろっているかを
   * アプリで確かめるときに使う。
   *
   * <pre>{@code
   * List<String> missing = FontLibrary.fileNames().stream()
   *     .filter(name -> !Files.isRegularFile(fonts.resolve(name)))
   *     .toList();
   * }</pre>
   */
  public static List<String> fileNames() {
    List<String> names = new ArrayList<>();
    for (Map.Entry<String, String> entry : FILE_STEMS) {
      names.add(fileNameOf(entry.getValue(), false));
      names.add(fileNameOf(entry.getValue(), true));
    }
    return List.copyOf(names);
  }

  private static String fileNameOf(String stem, boolean bold) {
    return stem + (bold ? "-Bold.ttf" : "-Regular.ttf");
  }

  /** font のキーのファイル名の前半。帳票の書体でなければ null。 */
  private static String stemOf(String fontKey) {
    for (Map.Entry<String, String> entry : FILE_STEMS) {
      if (entry.getKey().equals(fontKey)) {
        return entry.getValue();
      }
    }
    return null;
  }

  /** 書体のデータ。太字がなければ通常の太さを使う。 */
  byte[] faceData(String fontKey, boolean bold) {
    byte[] data = faces.get(keyOf(fontKey, bold));
    if (data == null && bold) {
      data = faces.get(keyOf(fontKey, false));
    }
    if (data == null) {
      throw new IllegalStateException(
          "書体「" + fontKey + "」の TTF がありません（" + stemOf(fontKey) + "-Regular.ttf など）");
    }
    return data;
  }

  /** 太字の TTF があるか（なければ通常の太さで描く）。 */
  boolean hasBold(String fontKey) {
    return faces.containsKey(keyOf(fontKey, true));
  }

  /**
   * 書体にない文字を探す順番：足したフォント、同じ系統（明朝かゴシックか）の他の書体、もう一方の系統の書体。
   * 読み込んでいない書体は飛ばす。太字なら太字の TTF を先に使う。
   */
  List<byte[]> fallbackChain(String fontKey, boolean bold) {
    List<byte[]> chain = new ArrayList<>(fallbacks);
    boolean serif = SERIF_KEYS.contains(fontKey);
    List<String> order = new ArrayList<>(serif ? SERIF_KEYS : SANS_KEYS);
    order.addAll(serif ? SANS_KEYS : SERIF_KEYS);
    for (String key : order) {
      if (key.equals(fontKey)) {
        continue;
      }
      byte[] data = bold && faces.containsKey(keyOf(key, true)) ? faces.get(keyOf(key, true)) : faces.get(keyOf(key, false));
      if (data != null) {
        chain.add(data);
      }
    }
    return chain;
  }

  private static String keyOf(String fontKey, boolean bold) {
    return fontKey + (bold ? ":bold" : ":regular");
  }

  private static byte[] readAll(Path file) {
    try {
      return Files.readAllBytes(file);
    } catch (IOException error) {
      throw new UncheckedIOException("フォントを読み込めません: " + file, error);
    }
  }
}
