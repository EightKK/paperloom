package dev.paperloom.pdf;

import dev.paperloom.pdf.barcode.Barcode;
import dev.paperloom.pdf.barcode.BarcodeException;
import dev.paperloom.pdf.barcode.BarcodeTexts;
import dev.paperloom.pdf.barcode.Barcodes;
import dev.paperloom.pdf.image.WebpDecoder;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Base64;

/** {@link LibraryCheck} の確認のうち、バーコードの符号化と WebP の復号。期待値は bwip-js・libwebp（Pillow）の出力。 */
final class CodecChecks {

  private CodecChecks() {}

  static void barcodes(CheckResults results) {
    results.check("Code 128", bars("code128", "TAG-001"), ReferencePatterns.CODE128);
    results.check("Code 39", bars("code39", "TAG-001"), ReferencePatterns.CODE39);
    results.check("EAN-13", bars("ean13", "4901234567894"), ReferencePatterns.EAN13);
    results.check("EAN-13（12桁）", bars("ean13", "490123456789"), ReferencePatterns.EAN13);
    results.check("NW-7", bars("codabar", "A412688035172A"), ReferencePatterns.CODABAR);
    results.check("GS1-128", bars("gs1-128", "(01)09501101530003(17)261231(10)LOT-A1"), ReferencePatterns.GS1_128);
    results.check("QR コード", matrix("qrcode", "TAG-261204-017"), ReferencePatterns.QR);
    results.check("DataMatrix", matrix("datamatrix", "ABC123"), ReferencePatterns.DATA_MATRIX);
    checkRejected(results, "EAN-13 のチェックディジット", "ean13", "4901234567890");
    results.check("QR コード（数字・英数字・バイトの混在）", pattern("qrcode", "PO#4500012345/ITEM:00010/QTY:120"), ReferencePatterns.QR_MIXED);
    results.check("DataMatrix（日本語は Base256）", pattern("datamatrix", "納品書 No.12345"), ReferencePatterns.DATA_MATRIX_BASE256);
    results.check("DataMatrix（英大文字は C40）", pattern("datamatrix", "DB+VGUGO"), ReferencePatterns.DATA_MATRIX_C40);
    results.check("GS1 DataMatrix", pattern("gs1-datamatrix", "(01)04912345678904(17)271231(10)LOT1"), ReferencePatterns.GS1_DATA_MATRIX);
    results.check("PDF417", pattern("pdf417", "PL-2026-001234"), ReferencePatterns.PDF417);
    results.check("ITF-14", pattern("itf14", "14912345678901"), ReferencePatterns.ITF14);
    results.check("EAN-8", pattern("ean8", "4901234"), ReferencePatterns.EAN8);
    results.check("UPC-A", pattern("upca", "01234567890"), ReferencePatterns.UPCA);
    results.check("カスタマバーコード", pattern("japanpost", "1050011-3-2-1"), ReferencePatterns.JAPAN_POST);
    checkRejected(results, "ITF-14 の桁数", "itf14", "12345");
    checkRejected(results, "NW-7 のスタート文字", "codabar", "123456");
    checkRejected(results, "GS1-128 の桁数", "gs1-128", "(01)123");
    checkRejected(results, "Code 39 の小文字", "code39", "abc");
  }

  /** WebP：可逆（透明あり）と非可逆を読む。値は libwebp（Pillow）で読んだものと同じ。 */
  static void webp(CheckResults results) throws IOException {
    Base64.Decoder base64 = Base64.getDecoder();
    BufferedImage lossless =
        WebpDecoder.decode(
            base64.decode(
                "UklGRkQAAABXRUJQVlA4TDcAAAAvBcAAEB8gEEhxeGMtECB48L9KIJCksz/gAoKi65YLYO+qoKCRpOZ7Bz+YwBwWERXR/zh59+MvAA=="));
    results.check("WebP（可逆）の大きさ", lossless.getWidth() + "x" + lossless.getHeight(), "6x4");
    results.check("WebP（可逆）の色", Integer.toHexString(lossless.getRGB(1, 0)), "ff0080ff");
    results.check("WebP（可逆）の半透明", Integer.toHexString(lossless.getRGB(2, 0)), "8014c828");
    BufferedImage lossy =
        WebpDecoder.decode(
            base64.decode(
                "UklGRj4AAABXRUJQVlA4IDIAAADQAQCdASoQABAAAMASJaACdLoB+AADsAD+98Rf/0Yfww/hh/jB//aln7Us/aln/aYgAA=="));
    results.check("WebP（非可逆）の色", Integer.toHexString(lossy.getRGB(8, 8) & 0xFFFFFF), "c72825");
  }

  private static String pattern(String symbology, String value) {
    Barcode barcode = Barcodes.encode(symbology, value, "M");
    return switch (barcode.kind()) {
      case FOUR_STATE -> BarcodeTexts.states(barcode);
      case MATRIX, STACKED -> BarcodeTexts.modules(barcode);
      default -> BarcodeTexts.bars(barcode);
    };
  }

  private static String bars(String symbology, String value) {
    return BarcodeTexts.bars(Barcodes.encode(symbology, value, "M"));
  }

  private static String matrix(String symbology, String value) {
    Barcode barcode = Barcodes.encode(symbology, value, "M");
    StringBuilder text = new StringBuilder();
    for (boolean[] row : barcode.modules()) {
      for (boolean module : row) {
        text.append(module ? '1' : '0');
      }
    }
    return text.toString();
  }

  private static void checkRejected(CheckResults results, String name, String symbology, String value) {
    try {
      Barcodes.encode(symbology, value, "M");
      results.fail(name + "：例外になりませんでした");
    } catch (BarcodeException expected) {
      results.pass();
    }
  }
}
