package dev.paperloom.print.ipp;

/** IPP の符号化で使うタグ（RFC 8010 3.5）。グループの区切りと、値の型を表す。 */
public final class IppTag {

  /** 操作の属性のグループ。 */
  public static final int OPERATION_ATTRIBUTES = 0x01;

  /** ジョブの属性のグループ。 */
  public static final int JOB_ATTRIBUTES = 0x02;

  /** 属性の終わり。この後に文書が続く（Print-Job）。 */
  public static final int END_OF_ATTRIBUTES = 0x03;

  /** プリンタの属性のグループ。 */
  public static final int PRINTER_ATTRIBUTES = 0x04;

  /** プリンタが対応していない属性のグループ（応答だけ）。 */
  public static final int UNSUPPORTED_ATTRIBUTES = 0x05;

  /** 区切りのタグの上限（RFC 8010 3.5.1）。これ以下のタグは値ではなく、グループの区切り。 */
  static final int MAX_DELIMITER = 0x0F;

  /** 帯域外の値：プリンタがその属性に対応していない。 */
  public static final int UNSUPPORTED = 0x10;

  /** 帯域外の値：値が分からない。 */
  public static final int UNKNOWN = 0x12;

  /** 帯域外の値：値がない。 */
  public static final int NO_VALUE = 0x13;

  public static final int INTEGER = 0x21;
  public static final int BOOLEAN = 0x22;
  public static final int ENUM = 0x23;
  public static final int OCTET_STRING = 0x30;
  public static final int DATE_TIME = 0x31;
  public static final int RESOLUTION = 0x32;
  public static final int RANGE_OF_INTEGER = 0x33;
  public static final int BEG_COLLECTION = 0x34;
  public static final int TEXT_WITH_LANGUAGE = 0x35;
  public static final int NAME_WITH_LANGUAGE = 0x36;
  public static final int END_COLLECTION = 0x37;
  public static final int TEXT_WITHOUT_LANGUAGE = 0x41;
  public static final int NAME_WITHOUT_LANGUAGE = 0x42;
  public static final int KEYWORD = 0x44;
  public static final int URI = 0x45;
  public static final int URI_SCHEME = 0x46;
  public static final int CHARSET = 0x47;
  public static final int NATURAL_LANGUAGE = 0x48;
  public static final int MIME_MEDIA_TYPE = 0x49;
  public static final int MEMBER_ATTR_NAME = 0x4A;

  private IppTag() {}

  /** グループの区切りのタグか。 */
  static boolean isDelimiter(int tag) {
    return tag <= MAX_DELIMITER;
  }

  /** 言語の付いた文字列（text・name）のタグか。値は言語と文字列の組で符号化する。 */
  static boolean isWithLanguage(int tag) {
    return tag == TEXT_WITH_LANGUAGE || tag == NAME_WITH_LANGUAGE;
  }

  /** 値をそのまま文字列として読めるタグか（言語なしの text・name と、keyword から memberAttrName まで）。 */
  static boolean isPlainText(int tag) {
    return tag == TEXT_WITHOUT_LANGUAGE || tag == NAME_WITHOUT_LANGUAGE || (tag >= KEYWORD && tag <= MEMBER_ATTR_NAME);
  }

  /** コレクションの構造を表すタグか。値としてそのまま送ると、コレクションの区切りと読まれてしまう。 */
  static boolean isCollectionStructure(int tag) {
    return tag == BEG_COLLECTION || tag == END_COLLECTION || tag == MEMBER_ATTR_NAME;
  }
}
