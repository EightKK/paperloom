package dev.paperloom.print;

import java.util.List;

/**
 * プリンタが受け取った印刷のジョブと、その状態。IPP だけで得られる。
 *
 * <p>プリンタから届いた文字列（IPP の値）は信頼できないので、
 * 制御文字（改行・ESC など）を空白に替え、1 つの値を 255 文字までに切ってある。
 *
 * @param id プリンタが付けたジョブの番号。状態の問い合わせ（{@link IppPrinter#job}）と取り消し（{@link IppPrinter#cancel}）に使う
 * @param state 状態
 * @param stateReasons 状態の理由（IPP の job-state-reasons の値。{@code job-printing}・{@code media-empty-error} など。
 *     「理由なし」の {@code none} は含まない）
 */
public record JobStatus(int id, JobState state, List<String> stateReasons) {

  public JobStatus {
    stateReasons = List.copyOf(stateReasons);
  }
}
