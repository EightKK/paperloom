package dev.paperloom.print;

import java.util.regex.Pattern;

/**
 * プリンタへ送る文書。中身のバイト列と、その形式（MIME タイプ）。
 *
 * <pre>{@code
 * PrintDocument.pdf(pdf);                                  // PaperloomPdf で作った PDF
 * PrintDocument.of(commands, PrintDocument.FORMAT_RAW);    // プリンタの言語（ラベルプリンタのコマンドなど）
 * }</pre>
 *
 * <p>形式は IPP ではプリンタに伝え、印刷できない形式なら断られる。Raw と LPR では伝える方法がなく、
 * プリンタが中身を見て判断する。
 */
public final class PrintDocument {

  /** PDF。 */
  public static final String FORMAT_PDF = "application/pdf";

  /** 形式を伝えず、プリンタに判断を任せる（プリンタの言語のデータなど）。 */
  public static final String FORMAT_RAW = "application/octet-stream";

  /** MIME タイプの形（type/subtype）。IPP の属性に書くので、引数や空白を含むものは受け取らない。 */
  private static final Pattern MIME_TYPE = Pattern.compile("[A-Za-z0-9!#$&^_.+-]{1,127}/[A-Za-z0-9!#$&^_.+-]{1,127}");

  private final byte[] data;
  private final String format;

  private PrintDocument(byte[] data, String format) {
    this.data = data;
    this.format = format;
  }

  /** PDF の文書。 */
  public static PrintDocument pdf(byte[] data) {
    return of(data, FORMAT_PDF);
  }

  /**
   * 形式を指定した文書。
   *
   * @param data 中身。大きな文書でメモリーを2倍使わないよう写しを作らないので、送り終わるまで書き換えない
   * @param format MIME タイプ（{@code application/pdf}・{@code image/pwg-raster} など）
   * @throws IllegalArgumentException 中身が空、または形式が MIME タイプの形でない
   */
  public static PrintDocument of(byte[] data, String format) {
    if (data == null || data.length == 0) {
      throw new IllegalArgumentException("印刷する文書の中身が空です");
    }
    if (format == null || !MIME_TYPE.matcher(format).matches()) {
      throw new IllegalArgumentException("文書の形式は MIME タイプ（application/pdf など）で書いてください：" + format);
    }
    return new PrintDocument(data, format);
  }

  /** 中身。書き換えてはいけない。 */
  public byte[] data() {
    return data;
  }

  /** 形式（MIME タイプ）。 */
  public String format() {
    return format;
  }
}
