package dev.paperloom.pdf.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;

/** 文字を枠に収める大きさ（fit: shrink・wrapShrink）。core の findFittingSize と同じ規則。 */
class TextFitterTest {

  @Test
  void 下限が文字の大きさより大きくても元の大きさより大きくしない() throws IOException {
    // fontPt 4.5 で minFontPt を省いた（既定の 5pt）定義。収まらなくても 4.5pt より大きくしない。
    Path fonts = fontDirectory();
    assumeTrue(fonts != null, "書体のフォルダ（PAPERLOOM_FONTS）がないので飛ばす");
    TextStyle style = new TextStyle("gothic", false, 4.5, 1.2, 0);
    List<Double> tried = new ArrayList<>();
    try (PDDocument document = new PDDocument();
        FontSession session = new FontSession(FontLibrary.fromDirectory(fonts), document)) {
      TextBlock block =
          TextFitter.shrink(
              size -> {
                tried.add(size.sizePt());
                return TextBlock.layout("とても長い文字の並び", size, session, 5, false, "left");
              },
              style,
              5,
              5,
              5);
      assertEquals(4.5, block.style().sizePt());
      assertEquals(true, tried.stream().allMatch(size -> size <= 4.5), "試した大きさ " + tried);
    }
  }

  private static Path fontDirectory() {
    String value = System.getenv("PAPERLOOM_FONTS");
    if (value == null || value.isBlank()) {
      return null;
    }
    Path directory = Path.of(value);
    return Files.isDirectory(directory) ? directory : null;
  }
}
