package dev.paperloom.pdf;

import dev.paperloom.pdf.validation.Issue;
import java.util.Objects;

/**
 * 描くときに見つけた問題（描けなかった部品など）と、それが出た印字データとページ。
 * 受け取り方は {@link RenderOptions.Builder#onRenderIssue}、描けない部品があれば PDF を作らない指定は
 * {@link RenderOptions.Builder#strict}。
 *
 * @param issue 問題。code・path・message はブラウザの診断（@paperloom/vue の collectDiagnostics）と同じ
 *     （render.barcode_invalid・render.asset_missing など。
 *     どの書体にもない文字の render.missing_glyph は Java だけが知らせる）
 * @param jobIndex 何番目の帳票か（0 から。renderAll に渡した FormJob の順。render・renderEach では 0）
 * @param recordIndex 何件目の印字データか（0 から。印字データの検証結果の場所 /件の番号 と同じ数え方。
 *     renderEach でも、分ける前の一覧での位置）
 * @param pageNumber 出力した PDF の何ページ目か（1 から。renderAll ではまとめた PDF で、renderEach では分けた PDF ごとに数える）
 */
public record RenderIssue(Issue issue, int jobIndex, int recordIndex, int pageNumber) {

  public RenderIssue {
    Objects.requireNonNull(issue, "issue");
  }

  public boolean isError() {
    return issue.isError();
  }

  /** 検証結果と同じ形に、印字データの場所とページを添える（例：エラー render.barcode_invalid /body/children/1 …（印字データ /0、PDF の 1 ページ目））。 */
  @Override
  public String toString() {
    return issue + "（印字データ /" + recordIndex + "、PDF の " + pageNumber + " ページ目）";
  }
}
