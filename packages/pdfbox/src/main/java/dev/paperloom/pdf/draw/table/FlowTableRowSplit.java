package dev.paperloom.pdf.draw.table;

import dev.paperloom.pdf.draw.table.FlowTableCells.Cell;
import dev.paperloom.pdf.draw.table.FlowTableCells.Tier;
import dev.paperloom.pdf.draw.table.RowPiece.PlacedCell;
import dev.paperloom.pdf.text.TextBlock;
import java.util.ArrayList;
import java.util.List;

/**
 * 流し込み型の表（{@link FlowTable}）の、1ページより高い行（2段の明細では1件）を、ページごとの部分（{@link RowPiece}）に
 * 分ける。Chrome の印刷と同じく、行の続きは次のページの見出しのすぐ下から描き、セルの文字は文字の行の境で分ける
 * （ページの境で文字の行を切らない）。規則は Chrome で印刷して確かめた（TallTableRowTest）。
 *
 * <ul>
 *   <li>セルごとに、ページに入るだけの文字の行を置き、残りを次のページに続ける。上の余白は最初のページだけに取る
 *   <li>最後の文字の行は、セルの下の余白と行の下の罫線と同じページに置く。入らなければ最後の行を次のページへ送る
 *   <li>改ページの後に1行だけを残さない（CSS の widows の既定値 2）。前のページに2行（orphans の既定値）を残せるときだけ送る
 *   <li>セルの最初の文字の行も入らなければ、セルの中身を上の余白ごと次のページへ送る
 *   <li>途中のページの部分は、ページの下端まで伸ばす（背景と縦の罫線）。下の罫線は最後の部分にだけ引く
 *   <li>バーコードは分けられないので、文字の1行と同じに扱う。ページの先頭でも入らないもの（描ける領域より高いもの）は、
 *       そのページに描いてページの境で切る
 * </ul>
 *
 * <p>2段の明細では、上段のセルを分けてから、上段の終わりから下段のセルを分ける。上段と下段は、分ける前の高さ（上下2段を
 * つないだセルの余りを割り振った高さ）より低くしない。上下2段をつないだセルの文字も同じ規則で分け、入りきらなければ
 * 下段を伸ばす。Chrome はここで1件の高さを伸ばさず、文字を表の下にはみ出させて次の行の文字と重ねるので、合わせない。
 */
final class FlowTableRowSplit {

  /** 改ページの後に残す、文字の行の数の下限（CSS の widows の既定値）。 */
  static final int WIDOWS = 2;
  /** widows のために行を次のページへ送るとき、前のページに残す行の数の下限（CSS の orphans の既定値）。 */
  static final int ORPHANS = 2;

  private static final double EPSILON_PX = 1e-6;

  /** 位置。page は行の最初のページから数えたページ、yPx はページの描ける領域の上端から。 */
  private record Position(int page, double yPx) {

    boolean isAfter(Position other) {
      return page != other.page ? page > other.page : yPx > other.yPx + EPSILON_PX;
    }
  }

  /** セルの中身の行 [from, to) を、page のページの topPx の位置に置く。 */
  private record Run(Cell cell, int page, double topPx, int from, int to) {}

  private final FlowTableGrid grid;
  private final double headerHeightPx;
  private final double pageHeightPx;
  /**
   * 続きのページで、セルの文字を置き始める位置。見出しの高さには、Java の行の位置の持ち方に合わせて、最初の行に入る
   * 見出しの下の罫線の半分を含めている。Chrome は続きの文字を見出しの罫線のすぐ下（その半分の上）から置くので、引く。
   */
  private final double continuationTopPx;

  /**
   * @param headerHeightPx 見出しの高さ（続きのページでは、見出しの下から行を描く）
   * @param pageHeightPx ページの描ける領域の高さ
   */
  FlowTableRowSplit(FlowTableGrid grid, double headerHeightPx, double pageHeightPx) {
    this.grid = grid;
    this.headerHeightPx = headerHeightPx;
    this.pageHeightPx = pageHeightPx;
    this.continuationTopPx = headerHeightPx - grid.headerBorderPx() / 2;
  }

  /**
   * 行を分ける。
   *
   * @param index 一覧の何件目か
   * @param topPx 最初のページで行を置く位置（描ける領域の上端から）
   * @return ページごとの部分。2つ目からは、次のページの見出しの下に置く
   */
  List<RowPiece> split(int index, FlowTableRow row, double topPx) {
    Position start = new Position(0, topPx);
    double padding = grid.paddingPx();
    double bottom = padding + row.bottomBorderPx();
    List<Run> runs = new ArrayList<>();
    if (row.cells().stream().noneMatch(cell -> cell.tier() == Tier.UPPER)) {
      Position end = place(row, Tier.BOTH, start, padding, bottom, advance(start, row.heightPx()), runs);
      return pieces(index, row, start, null, end, runs);
    }
    double tier = grid.tierBorderHalfPx();
    Position upperEnd = place(row, Tier.UPPER, start, padding, padding + tier, advance(start, row.upperHeightPx()), runs);
    Position lowerLeast = advance(upperEnd, row.heightPx() - row.upperHeightPx());
    Position end = place(row, Tier.LOWER, upperEnd, tier + padding, bottom, lowerLeast, runs);
    end = place(row, Tier.BOTH, start, padding, bottom, end, runs);
    return pieces(index, row, start, upperEnd, end, runs);
  }

  /**
   * tier の段のセルを start から置き、段の終わり（least とセルの終わりのうち、いちばん後ろ）を返す。
   *
   * @param leadingPx 段の上端から、セルの中身までの距離（上の余白と、段の間の罫線の半分）
   * @param trailingPx セルの中身の後ろに要る高さ（下の余白と罫線）
   */
  private Position place(
      FlowTableRow row, Tier tier, Position start, double leadingPx, double trailingPx, Position least, List<Run> runs) {
    Position end = least;
    for (Cell cell : row.cells()) {
      if (cell.tier() == tier) {
        Position cellEnd = flow(cell, start, leadingPx, trailingPx, runs);
        end = cellEnd.isAfter(end) ? cellEnd : end;
      }
    }
    return end;
  }

  /** セルの中身を、ページに入るだけずつ置く（runs に足す）。セルの終わり（下の余白と罫線の後ろ）を返す。 */
  private Position flow(Cell cell, Position start, double leadingPx, double trailingPx, List<Run> runs) {
    double[] heights = itemHeights(cell);
    if (heights.length == 0) {
      return advance(start, leadingPx + trailingPx);
    }
    int page = start.page();
    double y = start.yPx() + leadingPx;
    boolean moved = false;
    int from = 0;
    while (from < heights.length) {
      int count = fittingCount(heights, from, y, trailingPx);
      if (count == 0 && from == 0 && !moved) {
        moved = true;
        page++;
        y = headerHeightPx + grid.paddingPx();
        continue;
      }
      // ページの先頭でも入らない行は、そのページに描いて先へ進む（同じ行をいつまでも次のページへ送らない）。
      count = keepWidows(heights.length - from, Math.max(count, 1));
      runs.add(new Run(cell, page, y, from, from + count));
      for (int item = from; item < from + count; item++) {
        y += heights[item];
      }
      from += count;
      if (from < heights.length) {
        page++;
        y = continuationTopPx;
      }
    }
    return new Position(page, y + trailingPx);
  }

  /** topPx から置いて、ページに入る行の数。最後の行は、後ろに要る高さ（trailingPx）も同じページに入るときだけ数える。 */
  private int fittingCount(double[] heights, int from, double topPx, double trailingPx) {
    double y = topPx;
    int count = 0;
    for (int item = from; item < heights.length; item++) {
      double need = heights[item] + (item == heights.length - 1 ? trailingPx : 0);
      if (y + need > pageHeightPx + EPSILON_PX) {
        break;
      }
      y += heights[item];
      count++;
    }
    return count;
  }

  /** 改ページの後に残る行が WIDOWS より少なければ、前のページに ORPHANS 以上を残せるときだけ、行を次のページへ送る。 */
  private static int keepWidows(int remaining, int count) {
    int after = remaining - count;
    if (after <= 0 || after >= WIDOWS) {
      return count;
    }
    int kept = count - (WIDOWS - after);
    return kept >= ORPHANS ? kept : count;
  }

  /** start から、ページの境を越えながら lengthPx だけ進んだ位置。次のページでは見出しの下から数える。 */
  private Position advance(Position start, double lengthPx) {
    int page = start.page();
    double y = start.yPx();
    double rest = lengthPx;
    while (y + rest > pageHeightPx + EPSILON_PX) {
      rest -= Math.max(pageHeightPx - y, 0);
      page++;
      y = continuationTopPx;
    }
    return new Position(page, y + rest);
  }

  /** セルの中身の、分けられない単位ごとの高さ。文字は行ごと、バーコードは全体で1つ。 */
  private static double[] itemHeights(Cell cell) {
    if (cell.text() != null) {
      double[] heights = new double[cell.text().lines().size()];
      for (int line = 0; line < heights.length; line++) {
        heights[line] = cell.text().lineHeightPx(line);
      }
      return heights;
    }
    return cell.barcodeSpec() != null ? new double[] {cell.contentHeightPx()} : new double[0];
  }

  private List<RowPiece> pieces(int index, FlowTableRow row, Position start, Position upperEnd, Position end, List<Run> runs) {
    List<RowPiece> pieces = new ArrayList<>();
    for (int page = 0; page <= end.page(); page++) {
      double top = page == 0 ? start.yPx() : headerHeightPx;
      boolean last = page == end.page();
      List<PlacedCell> cells = new ArrayList<>();
      for (Run run : runs) {
        if (run.page() == page) {
          cells.add(new PlacedCell(slice(run), run.topPx() - top));
        }
      }
      boolean tierLine = upperEnd != null && upperEnd.page() == page && row.tierLineTopPx() >= 0;
      double tierLineTop = tierLine ? upperEnd.yPx() - grid.tierBorderHalfPx() - top : -1;
      double height = Math.max((last ? end.yPx() : pageHeightPx) - top, 0);
      pieces.add(new RowPiece(index, row, cells, height, last ? row.bottomBorderPx() : 0, tierLineTop, last));
    }
    return pieces;
  }

  private static Cell slice(Run run) {
    Cell cell = run.cell();
    if (cell.text() == null) {
      return cell;
    }
    TextBlock text = cell.text().slice(run.from(), run.to());
    return new Cell(cell.column(), cell.tier(), text, null, null, text.heightPx());
  }
}
