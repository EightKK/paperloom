package dev.paperloom.pdf.text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;

/**
 * 1つの PDF を作る間に使う書体の集まり。必要になった書体だけを読み込む。
 */
public final class FontSession implements AutoCloseable {

  private final FontLibrary library;
  private final PDDocument document;
  private final Map<byte[], FontFace> loaded = new IdentityHashMap<>();
  private final Map<byte[], FontFace> loadedVertical = new IdentityHashMap<>();
  private final Map<String, List<FontFace>> fallbacks = new HashMap<>();

  public FontSession(FontLibrary library, PDDocument document) {
    this.library = library;
    this.document = document;
  }

  /** 書体のキーと太さに対応する FontFace。 */
  public FontFace face(String fontKey, boolean bold) {
    return faceOf(library.faceData(fontKey, bold));
  }

  /** 同じ書体の縦書き用（句読点などを縦書きの字形にする）。 */
  public FontFace verticalOf(FontFace face) {
    return loadedVertical.computeIfAbsent(face.data(), key -> new FontFace(key, document, true));
  }

  /** 太字の TTF がないため、線で太らせて太字に見せる必要があるか。 */
  public boolean needsSyntheticBold(String fontKey, boolean bold) {
    return bold && !library.hasBold(fontKey);
  }

  /** 書体にない文字を描くフォントを、探す順に並べたもの（{@link FontLibrary#fallbackChain} を参照）。 */
  List<FontFace> fallbacks(String fontKey, boolean bold) {
    return fallbacks.computeIfAbsent(
        fontKey + (bold ? ":bold" : ":regular"),
        key -> {
          List<FontFace> faces = new ArrayList<>();
          for (byte[] data : library.fallbackChain(fontKey, bold)) {
            faces.add(faceOf(data));
          }
          return faces;
        });
  }

  private FontFace faceOf(byte[] data) {
    return loaded.computeIfAbsent(data, key -> new FontFace(key, document));
  }

  @Override
  public void close() {
    loaded.values().forEach(FontFace::close);
    loaded.clear();
    loadedVertical.values().forEach(FontFace::close);
    loadedVertical.clear();
  }
}
