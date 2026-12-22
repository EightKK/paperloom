package dev.paperloom.pdf.barcode;

/**
 * 帳票定義のバーコードの種類（symbology）ごとに、値を符号化する。
 *
 * <table>
 *   <tr><th>種類</th><th>内容</th></tr>
 *   <tr><td>code128</td><td>Code 128。ASCII の文字。コードセット A・B・C を、最も短くなるように切り替える</td></tr>
 *   <tr><td>gs1-128</td><td>GS1-128。(01)04912345678904(17)261231 のように、AI を括弧で囲んで書く</td></tr>
 *   <tr><td>code39</td><td>Code 39。数字・英大文字・- . 空白 $ / + %</td></tr>
 *   <tr><td>ean13</td><td>EAN-13（JAN）。12桁（チェックディジットを付ける）か13桁（確かめる）</td></tr>
 *   <tr><td>codabar</td><td>NW-7。前後にスタート・ストップ文字（A〜D）を付ける</td></tr>
 *   <tr><td>qrcode</td><td>QR コード（モデル2）。誤り訂正レベル L・M・Q・H</td></tr>
 *   <tr><td>datamatrix</td><td>DataMatrix（ECC 200、正方形）</td></tr>
 *   <tr><td>gs1-datamatrix</td><td>GS1 DataMatrix。gs1-128 と同じ書き方</td></tr>
 *   <tr><td>pdf417</td><td>PDF417。誤り訂正のレベルと列の数はデータの量で決める</td></tr>
 *   <tr><td>ean8</td><td>EAN-8（JAN 短縮）。7桁か8桁</td></tr>
 *   <tr><td>upca</td><td>UPC-A。11桁か12桁</td></tr>
 *   <tr><td>itf14</td><td>ITF-14（集合包装用商品コード）。13桁か14桁。枠（ベアラーバー）付き</td></tr>
 *   <tr><td>japanpost</td><td>郵便のカスタマバーコード。郵便番号7桁と住所表示番号</td></tr>
 * </table>
 */
public final class Barcodes {

  private Barcodes() {}

  /**
   * @param errorCorrection QR コードの誤り訂正レベル（L・M・Q・H）。ほかの種類では使わない
   * @throws BarcodeException 値をその種類のバーコードにできないとき
   */
  public static Barcode encode(String symbology, String value, String errorCorrection) {
    if (value == null || value.isEmpty()) {
      throw new BarcodeException("バーコードにする値が空です");
    }
    // どの種類でも、文字の片割れのある値は断る（core と同じく、種類ごとの決まりより先に確かめる）。
    BarcodeText.requireWellFormed(value);
    BarcodeLength.requireWithinLimit(symbology, value);
    return switch (symbology) {
      case "code128" -> Code128.encode(value);
      case "gs1-128" -> Code128.encodeGs1(value);
      case "code39" -> Code39.encode(value);
      case "ean13" -> Ean13.encode(value);
      case "codabar" -> Codabar.encode(value);
      case "qrcode" -> QrCode.encode(value, errorCorrection);
      case "datamatrix" -> DataMatrix.encode(value);
      case "gs1-datamatrix" -> DataMatrix.encodeGs1(value);
      case "pdf417" -> Pdf417.encode(value);
      case "ean8" -> Ean13.encodeEan8(value);
      case "upca" -> Ean13.encodeUpcA(value);
      case "itf14" -> Itf14.encode(value);
      case "japanpost" -> JapanPost.encode(value);
      default -> throw new BarcodeException("バーコードの種類「" + symbology + "」は使えません");
    };
  }

  /** 2次元バーコード（縦横の比を保って描く）か。 */
  public static boolean isTwoDimensional(String symbology) {
    return "qrcode".equals(symbology) || "datamatrix".equals(symbology) || "gs1-datamatrix".equals(symbology);
  }

  /** showText で値を文字にして添えられるか。2次元・PDF417・カスタマバーコードは添えない。 */
  public static boolean supportsHumanReadableText(String symbology) {
    return !isTwoDimensional(symbology) && !"pdf417".equals(symbology) && !"japanpost".equals(symbology);
  }
}
