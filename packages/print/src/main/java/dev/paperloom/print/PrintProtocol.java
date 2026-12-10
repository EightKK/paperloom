package dev.paperloom.print;

/** プリンタへの送り方。 */
public enum PrintProtocol {
  /** IPP（Internet Printing Protocol。RFC 8010・8011）。部数・両面などの指定と、状態の問い合わせができる。 */
  IPP,
  /** Raw（ポート 9100 に文書のバイト列をそのまま送る）。指定は伝えられない。 */
  RAW,
  /** LPR（RFC 1179）。部数だけ伝えられる。 */
  LPR
}
