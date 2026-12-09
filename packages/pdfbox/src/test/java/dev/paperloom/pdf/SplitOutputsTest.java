package dev.paperloom.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** --split の番号付きファイルの名前と、前の実行の残りの見つけ方・消し方。 */
class SplitOutputsTest {

  @TempDir Path directory;

  @Test
  void 番号は3桁にそろえ_拡張子がなければ_pdf_を付ける() {
    assertEquals(directory.resolve("out-001.pdf"), new SplitOutputs(directory.resolve("out.pdf")).numbered(1));
    assertEquals(directory.resolve("out-1000.pdf"), new SplitOutputs(directory.resolve("out.pdf")).numbered(1000));
    assertEquals(directory.resolve("out-002.pdf"), new SplitOutputs(directory.resolve("out")).numbered(2));
  }

  @Test
  void 名前の記号は正規表現として読まない() throws IOException {
    touch("bill(1).v2-001.pdf", "bill(1).v2-002.pdf", "bill(1)Xv2-001.pdf", "bill1.v2-001.pdf");
    assertEquals(
        List.of(directory.resolve("bill(1).v2-001.pdf"), directory.resolve("bill(1).v2-002.pdf")),
        new SplitOutputs(directory.resolve("bill(1).v2.pdf")).existing());
  }

  @Test
  void 拡張子のない出力は_pdf_の番号付きファイルを探す() throws IOException {
    touch("out-001.pdf", "out-001", "out-002.txt");
    assertEquals(List.of(directory.resolve("out-001.pdf")), new SplitOutputs(directory.resolve("out")).existing());
  }

  @Test
  void 番号付きの名前のフォルダは残りとみなさない() throws IOException {
    Files.createDirectory(directory.resolve("out-001.pdf"));
    assertEquals(List.of(), new SplitOutputs(directory.resolve("out.pdf")).existing());
  }

  @Test
  void 出力先のフォルダがなければ残りはない() throws IOException {
    assertEquals(List.of(), new SplitOutputs(directory.resolve("none/out.pdf")).existing());
  }

  @Test
  void replace_なら最初に開くときだけ残りを消す() throws IOException {
    touch("out-001.pdf", "out-002.pdf", "out-003.pdf");
    SplitOutputs outputs = new SplitOutputs(directory.resolve("out.pdf"));
    try (OutputStream first = outputs.open(1, true)) {
      first.write(1);
    }
    try (OutputStream second = outputs.open(2, true)) {
      second.write(2);
    }
    assertEquals(List.of(directory.resolve("out-001.pdf"), directory.resolve("out-002.pdf")), outputs.existing());
    assertEquals(1, Files.size(directory.resolve("out-001.pdf")));
  }

  @Test
  void replace_でなければ残りを消さない() throws IOException {
    touch("out-001.pdf", "out-002.pdf");
    SplitOutputs outputs = new SplitOutputs(directory.resolve("out.pdf"));
    outputs.open(1, false).close();
    assertEquals(List.of(directory.resolve("out-001.pdf"), directory.resolve("out-002.pdf")), outputs.existing());
  }

  @Test
  void 番号付きに見えても_001_から続いていないファイルは残りとみなさず_replace_でも消さない() throws IOException {
    touch("invoice-2025.pdf", "invoice-005.pdf");
    SplitOutputs alone = new SplitOutputs(directory.resolve("invoice.pdf"));
    assertEquals(List.of(), alone.existing());

    touch("invoice-001.pdf", "invoice-002.pdf");
    SplitOutputs outputs = new SplitOutputs(directory.resolve("invoice.pdf"));
    assertEquals(List.of(directory.resolve("invoice-001.pdf"), directory.resolve("invoice-002.pdf")), outputs.existing());
    outputs.open(1, true).close();
    assertTrue(Files.exists(directory.resolve("invoice-2025.pdf")));
    assertTrue(Files.exists(directory.resolve("invoice-005.pdf")));
    assertFalse(Files.exists(directory.resolve("invoice-002.pdf")));
  }

  private void touch(String... names) throws IOException {
    for (String name : names) {
      Files.writeString(directory.resolve(name), "前の実行");
    }
  }
}
