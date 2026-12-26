package dev.paperloom.pdf.draw;

/**
 * 描く部品の、帳票定義の中の場所（JSON Pointer）。描くときに見つけた問題（{@link DrawContext#report}）の path に使う。
 * vue の部品が data-pl-path に付ける値と同じ形にし、ブラウザの診断と同じ場所を指す。
 */
public final class ComponentPaths {

  /** 帳票の本体。 */
  public static final String BODY = "/body";
  /** 下地。 */
  public static final String BACKGROUND = "/background";

  /** 透かし。 */
  public static final String WATERMARK = "/watermark";
  /** ページ番号。 */
  public static final String PAGE_NUMBER = "/pagination/pageNumber";

  private ComponentPaths() {}

  /** box・stack・row の子。index は children の中の位置（表示の条件で描かない子も数える）。 */
  public static String child(String parent, int index) {
    return parent + "/children/" + index;
  }

  /** 表（table・fixedTable）の列。列の文字とバーコードの場所に使う。 */
  public static String column(String table, int index) {
    return table + "/columns/" + index;
  }
}
