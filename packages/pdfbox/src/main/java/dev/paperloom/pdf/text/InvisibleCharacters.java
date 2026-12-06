package dev.paperloom.pdf.text;

/**
 * 字形を持たない書式の文字（core の invisible-characters.ts と同じ範囲）。ブラウザ（Chrome）はこれらを幅のない、
 * 何も描かない文字として扱い、文字の間隔（letter-spacing）も足さない。Java でも同じく幅 0 で描かず、
 * 書体に字形がなくても見た目は変わらないので、書体にない文字（data.unsupported_character）として数えない。
 * 書体の .notdef（1em の四角）の幅で測ったり、書体にあるソフトハイフンの字形を描いたりすると、ブラウザと違ってしまう。
 */
public final class InvisibleCharacters {

  /** 開始と終わり（どちらも含む）のコードポイントの範囲。 */
  private static final int[][] RANGES = {
    {0x00ad, 0x00ad}, // ソフトハイフン
    {0x200b, 0x200f}, // ゼロ幅スペース・ゼロ幅非接合子・ゼロ幅接合子・左右の向きの印（LRM・RLM）
    {0x202a, 0x202e}, // 書く向きの埋め込み・上書き
    {0x2060, 0x2064}, // 単語結合子・見えない演算子
    {0x2066, 0x2069}, // 書く向きの分離
    {0xfe00, 0xfe0f}, // 異体字セレクタ
    {0xfeff, 0xfeff}, // ゼロ幅ノーブレークスペース（BOM）
    {0xe0100, 0xe01ef}, // 異体字セレクタ補助（漢字の異体字の指定 IVS）
  };

  private InvisibleCharacters() {}

  /** 何も描かない書式の文字か。 */
  public static boolean contains(int codePoint) {
    for (int[] range : RANGES) {
      if (codePoint >= range[0] && codePoint <= range[1]) {
        return true;
      }
    }
    return false;
  }
}
