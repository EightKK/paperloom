package dev.paperloom.print;

import java.util.Optional;

/** プリンタの状態（IPP の printer-state）。 */
public enum PrinterState {
  /** 待機している。 */
  IDLE(3),
  /** 印刷している。 */
  PROCESSING(4),
  /** 止まっている（紙切れ・紙づまり・カバーが開いている、など。理由は {@link PrinterStatus#stateReasons()}）。 */
  STOPPED(5),
  /** 分からない（状態を問い合わせられない送り方。接続はできている）。 */
  UNKNOWN(0);

  private final int code;

  PrinterState(int code) {
    this.code = code;
  }

  /** IPP の printer-state の値から。知らない値は空。 */
  public static Optional<PrinterState> ofCode(int code) {
    for (PrinterState state : values()) {
      if (state != UNKNOWN && state.code == code) {
        return Optional.of(state);
      }
    }
    return Optional.empty();
  }
}
