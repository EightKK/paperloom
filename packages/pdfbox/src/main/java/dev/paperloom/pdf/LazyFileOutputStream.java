package dev.paperloom.pdf;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 初めて書くときにファイルを作る出力先（コマンドラインの出力の PDF）。strict で描けない部品があって PDF を作らない
 * ときに、空のファイルを作らず、前からある同じ名前のファイルも書き換えないため（PaperloomPdf は、strict で止めるときは
 * 出力先に何も書かない）。
 */
final class LazyFileOutputStream extends OutputStream {

  private final Path file;
  private OutputStream opened;

  LazyFileOutputStream(Path file) {
    this.file = file;
  }

  @Override
  public void write(int value) throws IOException {
    open().write(value);
  }

  @Override
  public void write(byte[] bytes, int offset, int length) throws IOException {
    open().write(bytes, offset, length);
  }

  @Override
  public void flush() throws IOException {
    if (opened != null) {
      opened.flush();
    }
  }

  @Override
  public void close() throws IOException {
    if (opened != null) {
      opened.close();
    }
  }

  private OutputStream open() throws IOException {
    if (opened == null) {
      opened = Files.newOutputStream(file);
    }
    return opened;
  }
}
