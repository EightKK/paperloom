package dev.paperloom.print;

import java.util.Optional;

/** 印刷のジョブの状態（IPP の job-state）。 */
public enum JobState {
  /** 印刷を待っている。 */
  PENDING(3),
  /** 保留されている（利用者の操作を待っている、など）。 */
  PENDING_HELD(4),
  /** 印刷している。 */
  PROCESSING(5),
  /** 印刷の途中で止まっている（紙切れなど）。 */
  PROCESSING_STOPPED(6),
  /** 取り消された。 */
  CANCELED(7),
  /** プリンタが中止した。 */
  ABORTED(8),
  /** 印刷を終えた。 */
  COMPLETED(9);

  private final int code;

  JobState(int code) {
    this.code = code;
  }

  /** IPP の job-state の値。 */
  public int code() {
    return code;
  }

  /** これ以上は状態が変わらないか（終えた・取り消された・中止した）。 */
  public boolean isFinished() {
    return this == CANCELED || this == ABORTED || this == COMPLETED;
  }

  /** IPP の job-state の値から。知らない値は空。 */
  public static Optional<JobState> ofCode(int code) {
    for (JobState state : values()) {
      if (state.code == code) {
        return Optional.of(state);
      }
    }
    return Optional.empty();
  }
}
