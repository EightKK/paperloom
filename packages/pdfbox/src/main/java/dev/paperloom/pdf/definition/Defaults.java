package dev.paperloom.pdf.definition;

/**
 * 帳票定義で省略できる項目の既定値。core の DEFAULTS（packages/core/src/definition/defaults.ts）と同じ値にする。
 */
public final class Defaults {

  public static final double FONT_PT = 10;
  public static final double TABLE_FONT_PT = 9;
  public static final double LINE_HEIGHT = 1.2;
  public static final String TEXT_COLOR = "#000000";
  public static final String LINE_COLOR = "#000000";
  public static final double LINE_MM = 0.2;
  public static final String TABLE_LINE_COLOR = "#808080";
  public static final double TABLE_CELL_PADDING_MM = 1.2;
  public static final double FIXED_TABLE_HEADER_HEIGHT_MM = 6;
  public static final double BARCODE_TEXT_FONT_PT = 7;
  public static final double GAP_MM = 0;
  public static final double SHRINK_MIN_FONT_PT = 5;
  /** 流し込み型の表（table）の列に描くバーコードの高さ（mm）。 */
  public static final double TABLE_BARCODE_HEIGHT_MM = 8;
  /** 流し込み型の表（table）の列に描く画像の高さ（mm）。 */
  public static final double TABLE_IMAGE_HEIGHT_MM = 30;
  public static final double PAGE_NUMBER_FONT_PT = 9;
  public static final String PAGE_NUMBER_COLOR = "#000000";
  public static final double WATERMARK_FONT_PT = 48;
  public static final String WATERMARK_COLOR = "#c62828";
  public static final double WATERMARK_OPACITY = 0.2;
  public static final double WATERMARK_ANGLE_DEG = 30;
  /** 透かしを太字にするか。薄い色でも読めるように、既定は太字。 */
  public static final boolean WATERMARK_BOLD = true;
  /** 下地（background）を印刷するか。false は画面での位置合わせ用。 */
  public static final boolean BACKGROUND_PRINT = true;
  /** 数値の書式で3桁ごとの区切りを入れるか。 */
  public static final boolean NUMBER_GROUPING = true;
  /** 数値の書式の負の数の表し方。 */
  public static final String NUMBER_NEGATIVE = "minus";
  /** 文字の書式の padStart で埋める文字。 */
  public static final String PAD_START_CHAR = "0";
  /** 日付の書式の月名・曜日の言語。 */
  public static final String DATE_LOCALE = "ja";
  /** QRコードの誤り訂正レベル。 */
  public static final String QR_ERROR_CORRECTION = "M";
  /** labelSheet で、描ける領域の左上から最初のラベルまでのずらし（mm）。offsetXMm・offsetYMm の既定。 */
  public static final double LABEL_OFFSET_MM = 0;
  /** 帳票定義に font がないときの書体。 */
  public static final String FONT = "gothic";
  /** labelSheet でラベルを並べる順。 */
  public static final String LABEL_ORDER = "across";
  /** ページ番号（pagination.pageNumber）の表し方。 */
  public static final String PAGE_NUMBER_FORMAT = "current-total";
  /** 文字の横方向の揃え（text・cells・表の列）。 */
  public static final String HORIZONTAL_ALIGN = "left";
  /** 文字の縦方向の揃え（text）と、row の子の縦方向の揃え。 */
  public static final String VERTICAL_ALIGN = "top";
  /** text が枠に収まらないときの扱い。 */
  public static final String TEXT_FIT = "wrap";
  /** 固定行数の表（fixedTable）のセルに収まらないときの扱い。 */
  public static final String FIXED_TABLE_CELL_FIT = "shrink";
  /** text の書く向き。 */
  public static final String WRITING_MODE = "horizontal";
  /** 縦書きでの英数字の向き。 */
  public static final String TEXT_ORIENTATION = "mixed";
  /** 表の罫線の引き方。 */
  public static final String TABLE_BORDERS = "all";
  /** 表のグループの見出しを太字にするか。 */
  public static final boolean TABLE_GROUP_HEADER_BOLD = true;
  /** line・rule の線の種類。 */
  public static final String LINE_STYLE = "solid";
  /** image の枠への収め方。 */
  public static final String IMAGE_FIT = "contain";
  /** 部品を回す角度（度）。 */
  public static final double ROTATE_DEG = 0;
  /** 下地（background）の濃さ。 */
  public static final double BACKGROUND_OPACITY = 1;
  /** 日付の書式の暦。 */
  public static final String DATE_CALENDAR = "gregorian";

  private Defaults() {}
}
