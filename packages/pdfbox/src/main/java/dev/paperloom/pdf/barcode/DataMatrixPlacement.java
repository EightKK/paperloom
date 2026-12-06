package dev.paperloom.pdf.barcode;

/**
 * DataMatrix のコード語を、データ領域（位置検出パターンを除いた正方形）に置く。
 * 各コード語の8ビットを「U」字の形に並べ、斜めに往復しながら置いていく（ISO/IEC 16022 附属書 F）。
 */
final class DataMatrixPlacement {

  private final int rows;
  private final int columns;
  private final int[] codewords;
  private final boolean[][] modules;
  private final boolean[][] assigned;

  private DataMatrixPlacement(int[] codewords, int size) {
    this.rows = size;
    this.columns = size;
    this.codewords = codewords;
    this.modules = new boolean[size][size];
    this.assigned = new boolean[size][size];
  }

  static boolean[][] place(int[] codewords, int size) {
    DataMatrixPlacement placement = new DataMatrixPlacement(codewords, size);
    placement.placeAll();
    return placement.modules;
  }

  private void placeAll() {
    int position = 0;
    int row = 4;
    int column = 0;
    do {
      if (row == rows && column == 0) {
        corner1(position++);
      }
      if (row == rows - 2 && column == 0 && columns % 4 != 0) {
        corner2(position++);
      }
      if (row == rows - 2 && column == 0 && columns % 8 == 4) {
        corner3(position++);
      }
      if (row == rows + 4 && column == 2 && columns % 8 == 0) {
        corner4(position++);
      }
      do {
        if (row < rows && column >= 0 && !assigned[row][column]) {
          utah(row, column, position++);
        }
        row -= 2;
        column += 2;
      } while (row >= 0 && column < columns);
      row += 1;
      column += 3;
      do {
        if (row >= 0 && column < columns && !assigned[row][column]) {
          utah(row, column, position++);
        }
        row += 2;
        column -= 2;
      } while (row < rows && column >= 0);
      row += 3;
      column += 1;
    } while (row < rows || column < columns);
    if (!assigned[rows - 1][columns - 1]) {
      modules[rows - 1][columns - 1] = true;
      modules[rows - 2][columns - 2] = true;
    }
  }

  /** 1つのモジュールに、コード語 position の bit 番目（1 が最上位）を置く。 */
  private void module(int row, int column, int position, int bit) {
    if (row < 0) {
      row += rows;
      column += 4 - ((rows + 4) % 8);
    }
    if (column < 0) {
      column += columns;
      row += 4 - ((columns + 4) % 8);
    }
    int value = position < codewords.length ? codewords[position] : 0;
    modules[row][column] = ((value >> (8 - bit)) & 1) == 1;
    assigned[row][column] = true;
  }

  private void utah(int row, int column, int position) {
    module(row - 2, column - 2, position, 1);
    module(row - 2, column - 1, position, 2);
    module(row - 1, column - 2, position, 3);
    module(row - 1, column - 1, position, 4);
    module(row - 1, column, position, 5);
    module(row, column - 2, position, 6);
    module(row, column - 1, position, 7);
    module(row, column, position, 8);
  }

  private void corner1(int position) {
    module(rows - 1, 0, position, 1);
    module(rows - 1, 1, position, 2);
    module(rows - 1, 2, position, 3);
    module(0, columns - 2, position, 4);
    module(0, columns - 1, position, 5);
    module(1, columns - 1, position, 6);
    module(2, columns - 1, position, 7);
    module(3, columns - 1, position, 8);
  }

  private void corner2(int position) {
    module(rows - 3, 0, position, 1);
    module(rows - 2, 0, position, 2);
    module(rows - 1, 0, position, 3);
    module(0, columns - 4, position, 4);
    module(0, columns - 3, position, 5);
    module(0, columns - 2, position, 6);
    module(0, columns - 1, position, 7);
    module(1, columns - 1, position, 8);
  }

  private void corner3(int position) {
    module(rows - 3, 0, position, 1);
    module(rows - 2, 0, position, 2);
    module(rows - 1, 0, position, 3);
    module(0, columns - 2, position, 4);
    module(0, columns - 1, position, 5);
    module(1, columns - 1, position, 6);
    module(2, columns - 1, position, 7);
    module(3, columns - 1, position, 8);
  }

  private void corner4(int position) {
    module(rows - 1, 0, position, 1);
    module(rows - 1, columns - 1, position, 2);
    module(0, columns - 3, position, 3);
    module(0, columns - 2, position, 4);
    module(0, columns - 1, position, 5);
    module(1, columns - 3, position, 6);
    module(1, columns - 2, position, 7);
    module(1, columns - 1, position, 8);
  }
}
