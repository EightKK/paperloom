package dev.paperloom.pdf.barcode;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * GS1 の値を断るときの説明。帳票の診断（render.barcode_invalid）にそのまま出るので、どの AI の何が問題かを書く。
 * 受け付ける・断るの判定そのものは Gs1ParityTest（test/parity/gs1.json）で確かめる。
 */
class Gs1LintTest {

  @ParameterizedTest(name = "{0}")
  @CsvSource(
      delimiter = '|',
      value = {
        "(30)ABC | AI (30) | 数字以外の文字",
        "(17)261331 | AI (17) | 月が 01〜12 ではありません",
        "(01)04912345678904(10)ABCDEFGHIJKLMNOPQRSTUVWXYZ | AI (10) | 長すぎます（20 文字まで",
        "(01)123 | AI (01) | 短すぎます（14 文字以上",
        "(01)04912345678901 | AI (01) | チェックディジット",
        "(04)1234567890123456 | AI (04) | GS1 の AI ではありません",
        "(01)04912345678904(10)A(10)B | AI (10) | データが違います",
        "(01)04912345678904(3101)000100(3102)000200 | AI (310n) | 一緒に使えません",
      })
  void 断る理由にAIと問題を書く(String value, String ai, String problem) {
    BarcodeException error = assertThrows(BarcodeException.class, () -> Barcodes.encode("gs1-128", value, "M"));
    assertTrue(error.getMessage().contains(ai) && error.getMessage().contains(problem), error.getMessage());
  }

  @Test
  void 必要なAIはGS1_DataMatrixでだけ確かめる() {
    assertDoesNotThrow(() -> Barcodes.encode("gs1-128", "(10)ABC", "M"));
    BarcodeException error =
        assertThrows(BarcodeException.class, () -> Barcodes.encode("gs1-datamatrix", "(10)ABC", "M"));
    assertTrue(error.getMessage().contains("AI (10)") && error.getMessage().contains("(01)"), error.getMessage());
  }
}
