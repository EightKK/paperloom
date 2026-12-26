/**
 * @paperloom/vue が描く DOM のうち、プレビューが頼りにしている印（クラス名と属性）。
 * vue はこれらを公開していないので、ここに1か所にまとめる。vue の部品で名前や付け方を変えたら、ここを直す。
 * 付けている場所は、PaperloomDocument.vue（.pl-document）、FormSheet.vue（.pl-sheet・.pl-label）、
 * components/nodes の各部品（data-pl-path）、TextNode.vue・CellsText.vue（文字の要素と data-pl-check）、
 * TableNode.vue（見出しのセル）、TableNode.vue・FixedTableNode.vue（data-pl-cell）。
 */
export const VUE_DOM = {
  /** 帳票全体（PaperloomDocument の根の要素）。 */
  document: '.pl-document',
  /** 用紙1枚（ページ、ラベル用紙の1枚）。 */
  sheet: '.pl-sheet',
  /** ラベル用紙の1面。 */
  label: '.pl-label',
  /** 部品の要素に付く、帳票定義の中の場所（JSON Pointer）。 */
  pathAttribute: 'data-pl-path',
  /** 文字の部品で、描いた文字を持つ要素（ふつうの文字と桁枠）。 */
  textContent: '.pl-text__content, .pl-cells',
  /** 描画側がはみ出しを確かめる要素に付く属性。 */
  checkAttribute: 'data-pl-check',
  /** checkAttribute の値のうち、はみ出しを確かめるもの。 */
  overflowCheck: 'overflow',
  /** 表のセルに付く、行と列を表す名前（describe-cell.ts の parseCellKey で読む）。 */
  cellAttribute: 'data-pl-cell',
  /** 流し込み型の表（table）の、列ごとの見出しのセルの名前（cellAttribute の値）の先頭。列の幅を測るのに使う。 */
  columnHeaderKey: 'header-',
} as const;
