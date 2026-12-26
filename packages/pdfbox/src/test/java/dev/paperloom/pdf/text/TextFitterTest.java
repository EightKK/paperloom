package dev.paperloom.pdf.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.paperloom.pdf.ParityCases;
import dev.paperloom.pdf.TestPaths;
import dev.paperloom.pdf.json.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 文字を枠に収める大きさ（fit: shrink・wrapShrink）。core の findFittingSize と同じ規則。 */
class TextFitterTest {

  @Test
  void 下限が文字の大きさより大きくても元の大きさより大きくしない() throws IOException {
    // fontPt 4.5 で minFontPt を省いた（既定の 5pt）定義。収まらなくても 4.5pt より大きくしない。
    Path fonts = TestPaths.fonts();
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
              candidate -> TextFitter.fits(candidate, 5, 5));
      assertEquals(4.5, block.style().sizePt());
      assertEquals(true, tried.stream().allMatch(size -> size <= 4.5), "試した大きさ " + tried);
    }
  }

  /** はみ出しの判定の許容（1px）まで許すと、最後の文字の端が枠で切れる。 */
  @Test
  void 縮めた1行の文字は_枠の幅を1pxの許容の分もはみ出さない() {
    double boxPx = 100;
    // 1pt あたり 10px の幅の文字。10pt（100px）なら収まり、10.25pt（102.5px）は収まらない。
    TextFitter.Layout exact = (style, wrap) -> new TextBlock(List.of(), 0, style.sizePt() * 10, style);
    // 1pt あたり 10.09px の幅の文字。10pt（100.9px）は許容（1px）には入るが、端が切れる。
    TextFitter.Layout wide = (style, wrap) -> new TextBlock(List.of(), 0, style.sizePt() * 10.09, style);
    TextStyle style = new TextStyle("gothic", false, 12, 1.2, 0);
    assertEquals(10, TextFitter.fit("shrink", exact, style, 5, boxPx, boxPx).style().sizePt());
    assertEquals(9.75, TextFitter.fit("shrink", wide, style, 5, boxPx, boxPx).style().sizePt());
  }

  static Stream<Arguments> parityCases() {
    return ParityCases.read("fitting-size.json").objects("cases").stream()
        .map(item -> Arguments.of(Named.of(item.string("name"), item)));
  }

  /** 縮小の探索。入力と期待値は test/parity/fitting-size.json で、core のテストも同じファイルを読む。 */
  @ParameterizedTest
  @MethodSource("parityCases")
  void coreと同じ大きさまで縮める(JsonObject item) {
    double boxPx = 100;
    double limitPt = item.number("limitPt");
    // 書体を使わずに確かめるため、limitPt 以下なら枠に収まり、超えれば収まらない幅の文字とする。
    TextBlock block =
        TextFitter.shrink(
            style -> new TextBlock(List.of(), 0, style.sizePt() <= limitPt ? boxPx : boxPx * 2, style),
            new TextStyle("gothic", false, item.number("maxPt"), 1.2, 0),
            item.number("minPt"),
            candidate -> TextFitter.fits(candidate, boxPx, boxPx));
    assertEquals(item.number("sizePt"), block.style().sizePt());
    assertEquals(item.bool("fits", false), TextFitter.fits(block, boxPx, boxPx));
  }
}
