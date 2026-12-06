package dev.paperloom.pdf.text;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 書体のファイル名。アプリは fileNames() で、そろっているかを確かめる。 */
class FontLibraryTest {

  @Test
  void 書体のファイル名を書体ごとに_Regular_と_Bold_の順に並べる() {
    List<String> names = FontLibrary.fileNames();
    assertEquals(12, names.size());
    assertEquals(List.of("BIZUDGothic-Regular.ttf", "BIZUDGothic-Bold.ttf"), names.subList(0, 2));
    assertEquals(List.of("ZenMaruGothic-Regular.ttf", "ZenMaruGothic-Bold.ttf"), names.subList(10, 12));
  }

  @Test
  void フォルダからは_fileNames_の名前のファイルを読む(@TempDir Path directory) throws IOException {
    byte[] data = {1, 2, 3};
    Files.write(directory.resolve(FontLibrary.fileNames().get(2)), data);
    FontLibrary library = FontLibrary.fromDirectory(directory);
    assertArrayEquals(data, library.faceData("mincho", false));
  }
}
