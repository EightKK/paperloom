package dev.paperloom.pdf;

import java.nio.file.Path;
import java.util.List;

/**
 * ライブラリの動作の確認。java コマンドだけでも動かせる（mvn test では LibraryCheckTest から動く）。
 *
 * <pre>
 * java -cp （クラスパス） dev.paperloom.pdf.LibraryCheck [フォントのフォルダ] [作例のフォルダ]
 * </pre>
 *
 * フォントと作例のフォルダを渡すと、作例を PDF にする確認もする。失敗が1つでもあれば終了コード 1 で終わる。
 *
 * <p>確かめる内容は、まとまりごとのクラスにある：値の書式と表示の条件（{@link ValueChecks}）、ページ分けと複写式
 * （{@link PaginationChecks}）、検証（{@link ValidationChecks}）、バーコードと WebP（{@link CodecChecks}）、作例の PDF
 * （{@link PdfChecks}）。
 */
public final class LibraryCheck {

  private LibraryCheck() {}

  public static void main(String[] arguments) throws Exception {
    Path fonts = arguments.length >= 2 ? Path.of(arguments[0]) : null;
    Path samples = arguments.length >= 2 ? Path.of(arguments[1]) : null;
    CheckResults results = check(fonts, samples);
    List<String> failures = results.failures();
    System.out.println("成功 " + results.passed() + " 件、失敗 " + failures.size() + " 件");
    failures.forEach(failure -> System.out.println("  失敗: " + failure));
    System.exit(failures.isEmpty() ? 0 : 1);
  }

  /**
   * すべての確認をして、失敗の一覧を返す。
   *
   * @param fonts フォントのフォルダ。null なら、PDF にする確認をしない
   * @param samples 作例のフォルダ（examples/business-app/forms）
   */
  static List<String> run(Path fonts, Path samples) throws Exception {
    return check(fonts, samples).failures();
  }

  private static CheckResults check(Path fonts, Path samples) throws Exception {
    CheckResults results = new CheckResults();
    ValueChecks.formats(results);
    ValueChecks.conditions(results);
    PaginationChecks.references(results);
    PaginationChecks.pagination(results);
    CodecChecks.barcodes(results);
    PaginationChecks.copies(results);
    ValidationChecks.validation(results);
    CodecChecks.webp(results);
    if (fonts != null && samples != null) {
      PdfChecks.rendering(results, fonts, samples);
      PdfChecks.documents(results, fonts, samples);
    }
    return results;
  }
}
