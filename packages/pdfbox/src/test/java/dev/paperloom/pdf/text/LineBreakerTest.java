package dev.paperloom.pdf.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 折り返す位置。期待値は、Vue の描画と同じ条件（lang="ja"、white-space: pre-wrap、line-break: strict）で
 * Chrome 158 に描かせて測ったもの。JDK の BreakIterator は「・」「…」の前や「TEL:03」の : の後ろで区切っていた。
 */
class LineBreakerTest {

  static Stream<Arguments> chromeSegments() {
    return Stream.of(
        // 中黒・三点リーダ・二点リーダの前では区切らない
        segments("東京・大阪・名古屋", "東", "京・", "大", "阪・", "名", "古", "屋"),
        segments("A4・B5", "A4・", "B5"),
        segments("お問い合わせ先…", "お", "問", "い", "合", "わ", "せ", "先…"),
        segments("以下‥省略", "以", "下‥", "省", "略"),
        segments("漢……漢", "漢……", "漢"),
        // ASCII の記号。: と / の後ろでは区切らず、- と ? の後ろでは区切る（Blink 独自の表）
        segments("TEL:03-1234-5678", "TEL:03-", "1234-", "5678"),
        segments("FAX 03-1234-5679", "FAX ", "03-", "1234-", "5679"),
        segments("品番:ABC-123/XL", "品", "番:ABC-", "123/XL"),
        segments("https://example.com/path/to/page?x=1&y=2#top", "https://example.com/path/to/page?", "x=1&y=2#top"),
        segments("info@example.co.jp", "info@example.co.jp"),
        segments("Hello, World!", "Hello, ", "World!"),
        segments("a, b; c", "a, ", "b; ", "c"),
        segments("e.g. this", "e.g. ", "this"),
        segments("f(x)=y", "f(x)=y"),
        segments("(note)", "(note)"),
        segments("[1]", "[1]"),
        segments("a+b=c", "a+b=c"),
        segments("ABCD-1234", "ABCD-", "1234"),
        segments("-1234", "-1234"),
        segments("x -1", "x ", "-1"),
        segments("a--b", "a-", "-", "b"),
        segments("Why?Because", "Why?", "Because"),
        // 数。桁区切り・小数点・通貨記号・パーセント（1.¥ は区切り、1.€ は区切らない）
        segments("1,234,567円", "1,234,567", "円"),
        segments("¥1,234", "¥1,234"),
        segments("$1,234.56", "$1,234.56"),
        segments("12.5%", "12.5%"),
        segments("税率10%対象", "税", "率", "10%", "対", "象"),
        segments("値引き -500円", "値", "引", "き ", "-500", "円"),
        segments("¥(1,000)", "¥", "(1,000)"),
        segments("1.¥", "1.", "¥"),
        segments("1.€", "1.€"),
        segments("25℃", "25℃"),
        segments("±0.5mm", "±0.5mm"),
        // 長音符・繰り返し記号・小書きの仮名は行頭に置かない
        segments("コンピューター", "コ", "ン", "ピュー", "ター"),
        segments("佐々木様", "佐々", "木", "様"),
        segments("時々刻々", "時々", "刻々"),
        segments("ちょっと待って", "ちょっ", "と", "待っ", "て"),
        segments("キャッシュ", "キャッ", "シュ"),
        segments("ﾃｽﾄｰﾃﾞｰﾀ", "ﾃ", "ｽ", "ﾄｰ", "ﾃﾞｰ", "ﾀ"),
        segments("ゞゝヽヾ", "ゞゝヽヾ"),
        // 括弧と句読点
        segments("「こんにちは」と言った。", "「こ", "ん", "に", "ち", "は」", "と", "言っ", "た。"),
        segments("『書名』（第2版）", "『書", "名』", "（第", "2", "版）"),
        segments("【重要】お知らせ", "【重", "要】", "お", "知", "ら", "せ"),
        segments("〔注〕参照", "〔注〕", "参", "照"),
        segments("一、二、三。", "一、", "二、", "三。"),
        segments("はい！いいえ？", "は", "い！", "い", "い", "え？"),
        segments("えっ！？", "えっ！？"),
        segments("数量：10個", "数", "量：", "10", "個"),
        segments("（株）山田商事", "（株）", "山", "田", "商", "事"),
        // 全角の英数字・半角の片仮名は1文字ずつ区切れる
        segments("ＡＢＣ１２３", "Ａ", "Ｂ", "Ｃ", "１", "２", "３"),
        segments("ｱｲｳｴｵ", "ｱ", "ｲ", "ｳ", "ｴ", "ｵ"),
        segments("日本語English混在", "日", "本", "語", "English", "混", "在"),
        segments("Paperloomで帳票を印刷", "Paperloom", "で", "帳", "票", "を", "印", "刷"),
        segments("PDF出力", "PDF", "出", "力"),
        // ダッシュと波線（〜 は行頭に置かない。～ は置ける）
        segments("10〜20個", "10〜", "20", "個"),
        segments("10～20個", "10", "～", "20", "個"),
        segments("ABC—DEF", "ABC", "—", "DEF"),
        segments("あ――い", "あ", "――", "い"),
        segments("漢‐字", "漢‐", "字"),
        segments("abc‐def", "abc‐", "def"),
        segments("‐abc", "‐abc"),
        segments("a–b", "a–", "b"),
        segments("–abc", "–abc"),
        // 引用符
        segments("“quoted”と言った", "“quoted”と", "言っ", "た"),
        segments("漢“漢”漢", "漢", "“漢”", "漢"),
        segments("«guillemets»", "«guillemets»"),
        // 空白・ゼロ幅スペース・全角空白（空白の後ろではぶら下げる）・改行しない空白・タブ
        segments("あいう\u200Bえお", "あ", "い", "う\u200B", "え", "お"),
        segments("abc\u200Bdef", "abc\u200B", "def"),
        segments("abc\u00A0def", "abc\u00A0def"),
        segments("あ\u3000い", "あ\u3000", "い"),
        segments("abc\u3000def", "abc\u3000", "def"),
        segments("a \u3000」", "a \u3000", "」"),
        segments("山田\u3000太郎\u3000様", "山", "田\u3000", "太", "郎\u3000", "様"),
        segments("a\tb", "a\t", "b"),
        segments("a  b", "a  ", "b"),
        // 絵文字（肌の色を変えられない絵文字と肌の色の間は区切る）
        segments("ok👍🏻ok", "ok", "👍🏻", "ok"),
        segments("😀🏻", "😀", "🏻"),
        segments("🇯🇵🇺🇸", "🇯🇵", "🇺🇸"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("chromeSegments")
  void Chromeと同じ位置で折り返せる(String text, List<String> expected) {
    int[] codePoints = text.codePoints().toArray();
    boolean[] breaks = BreakOpportunities.of(codePoints);
    List<String> segments = new ArrayList<>();
    int start = 0;
    for (int index = 1; index <= codePoints.length; index++) {
      if (index == codePoints.length || breaks[index]) {
        segments.add(new String(codePoints, start, index - start));
        start = index;
      }
    }
    assertEquals(expected, segments);
  }

  static Stream<Arguments> chromeLines() {
    return Stream.of(
        lines("あいう・えお", 3, "あい", "う・え", "お"),
        lines("東京・大阪・名古屋", 4, "東京・大", "阪・名古", "屋"),
        lines("お問い合わせ先…", 6, "お問い合わせ", "先…"),
        lines("コンピューター", 3, "コン", "ピュー", "ター"),
        lines("「こんにちは」と言った。", 4, "「こんに", "ちは」と", "言った。"),
        // 全角空白は行末にぶら下げる（幅に数えない）。
        lines("山田　太郎　様", 3, "山田　", "太郎　", "様"),
        lines("TEL:03-1234-5678", 4, "TEL:03-", "1234-", "5678"),
        // 枠より長い語は、文字の途中で折り返す（overflow-wrap: anywhere）。
        lines("https://example.com/a?x=1", 5, "https://ex", "ample.com/", "a?x=1"),
        lines("ABCDEFGHIJ", 2, "ABCD", "EFGH", "IJ"),
        lines("Hello, World!", 3.5, "Hello, ", "World!"));
  }

  @ParameterizedTest(name = "{0}（幅 {1}em）")
  @MethodSource("chromeLines")
  void 枠の幅でChromeと同じ行に分ける(String text, double widthEm, List<String> expected) {
    List<String> lines = LineBreaker.wrap(monospace(text), widthEm).stream().map(LineBreakerTest::textOf).toList();
    assertEquals(expected, lines);
  }

  private static Arguments segments(String text, String... expected) {
    return Arguments.of(text, List.of(expected));
  }

  private static Arguments lines(String text, double widthEm, String... expected) {
    return Arguments.of(text, widthEm, List.of(expected));
  }

  /** 測ったときの書体（BIZ UDGothic）と同じ等幅：ASCII は半角（0.5em）、それ以外は全角（1em）。幅の単位は em。 */
  private static ShapedText monospace(String text) {
    return new ShapedText(
        text.codePoints()
            .mapToObj(codePoint -> new ShapedText.Glyph(Character.toString(codePoint), codePoint, null, codePoint < 0x80 ? 0.5 : 1))
            .toList());
  }

  private static String textOf(ShapedText line) {
    StringBuilder text = new StringBuilder();
    line.glyphs().forEach(glyph -> text.append(glyph.text()));
    return text.toString();
  }
}
