package example.businessapp.forms;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.stream.Stream;

/**
 * サーバで PDF を作るのに要る書体のファイル。作例の帳票は6書体を使い分けるので、
 * packages/pdfbox/scripts/download-fonts.sh が取得する6書体の Regular と Bold（Google Fonts の配布物と同じ
 * ファイル名）がすべてそろっているときだけ、PDF を作れるものとする。
 */
final class FontFiles {

  /** 書体のファイル名の前半（Java のライブラリの FontLibrary が読む名前と同じ）。 */
  private static final List<String> STEMS = List.of(
      "BIZUDGothic", "BIZUDMincho", "BIZUDPGothic", "BIZUDPMincho", "ZenOldMincho", "ZenMaruGothic");

  private static final List<String> REQUIRED = STEMS.stream()
      .flatMap(stem -> Stream.of(stem + "-Regular.ttf", stem + "-Bold.ttf"))
      .toList();

  /** 足りないファイルの名前を、画面に出す文に並べる数。多すぎると読めないので、残りは件数だけにする。 */
  private static final int LISTED_NAMES = 3;

  /** TTF の先頭の表の一覧の大きさ（版・表の数など）と、表1つ分の記載の大きさ（バイト）。 */
  private static final int HEADER_BYTES = 12;
  private static final int TABLE_RECORD_BYTES = 16;

  private FontFiles() {}

  /**
   * directory に足りない書体のファイル名。空のファイルや取得の途中で切れたファイルも、足りないものとする。
   */
  static List<String> missing(Path directory) {
    return REQUIRED.stream().filter(name -> !isComplete(directory.resolve(name))).toList();
  }

  /** 書体が足りないことを、画面に出せる文にする。 */
  static String describeMissing(Path directory, List<String> missing) {
    String names = String.join("、", missing.subList(0, Math.min(missing.size(), LISTED_NAMES)))
        + (missing.size() > LISTED_NAMES ? " ほか " + (missing.size() - LISTED_NAMES) + " 件" : "");
    return "書体が足りないため、サーバで PDF を作れません（" + directory + " に " + names + " がありません）。"
        + "packages/pdfbox/scripts/download-fonts.sh で取得し、business-app.fonts-dir に指定してください";
  }

  /**
   * TTF の表の一覧（ファイルの先頭）を読み、どの表もファイルの中に収まっているか。取得が途中で切れた
   * ファイルは、後ろの表がファイルからはみ出すので見分けられる（scripts/dev.ps1 の Test-FontFile と同じ）。
   * 先頭だけを読むので、状態の問い合わせ（/api/status）のたびに呼んでも重くない。
   */
  private static boolean isComplete(Path file) {
    if (!Files.isRegularFile(file)) {
      return false;
    }
    try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
      ByteBuffer header = ByteBuffer.allocate(HEADER_BYTES);
      if (channel.read(header, 0) < HEADER_BYTES) {
        return false;
      }
      int tableCount = Short.toUnsignedInt(header.getShort(4));
      ByteBuffer records = ByteBuffer.allocate(tableCount * TABLE_RECORD_BYTES);
      if (tableCount == 0 || channel.read(records, HEADER_BYTES) < records.capacity()) {
        return false;
      }
      for (int index = 0; index < tableCount; index++) {
        long offset = Integer.toUnsignedLong(records.getInt(index * TABLE_RECORD_BYTES + 8));
        long length = Integer.toUnsignedLong(records.getInt(index * TABLE_RECORD_BYTES + 12));
        if (offset + length > channel.size()) {
          return false;
        }
      }
      return true;
    } catch (IOException error) {
      return false;
    }
  }
}
