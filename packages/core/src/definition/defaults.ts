/**
 * 帳票定義で省略できる項目の既定値。
 * 描画側（@paperloom/vue）と仕様書はこの値を参照し、別の場所に既定値を書かない。
 */
export const DEFAULTS = {
  /**
   * 帳票定義の font を省略したときの書体。Java の描画と、印字データの文字が書体にあるかの検証で使う。
   * ブラウザではアプリの CSS が決める（通常はこの書体を読み込む）。
   */
  font: 'gothic',
  fontPt: 10,
  tableFontPt: 9,
  lineHeight: 1.2,
  textColor: '#000000',
  lineColor: '#000000',
  lineMm: 0.2,
  tableLineColor: '#808080',
  tableCellPaddingMm: 1.2,
  fixedTableHeaderHeightMm: 6,
  barcodeTextFontPt: 7,
  /** 流し込み型の表（table）の列に描くバーコードの高さ（mm）。 */
  tableBarcodeHeightMm: 8,
  /** 流し込み型の表（table）の列に描く画像の高さ（mm）。 */
  tableImageHeightMm: 30,
  pageNumberFontPt: 9,
  pageNumberColor: '#000000',
  gapMm: 0,
  /** 縮小して収めるときの下限。これより小さい文字はラベルで読み取りにくい。 */
  shrinkMinFontPt: 5,
  watermarkFontPt: 48,
  watermarkColor: '#c62828',
  watermarkOpacity: 0.2,
  watermarkAngleDeg: 30,
  /** 透かしを太字にするか。薄い色でも読めるように、既定は太字。 */
  watermarkBold: true,
  /** 下地（background）を印刷するか。false は画面での位置合わせ用。 */
  backgroundPrint: true,
  /** 数値の書式で3桁ごとの区切りを入れるか。 */
  numberGrouping: true,
  /** 数値の書式の負の数の表し方。 */
  numberNegative: 'minus',
  /** 文字の書式の padStart で埋める文字。 */
  padStartChar: '0',
  /** 日付の書式の月名・曜日の言語。 */
  dateLocale: 'ja',
  /** QRコードの誤り訂正レベル。 */
  qrErrorCorrection: 'M',
  /** labelSheet で、描ける領域の左上から最初のラベルまでのずらし（mm）。offsetXMm・offsetYMm の既定。 */
  labelOffsetMm: 0,
  /** labelSheet でラベルを並べる順。 */
  labelOrder: 'across',
  /** ページ番号（pagination.pageNumber）の表し方。 */
  pageNumberFormat: 'current-total',
  /** 文字の横方向の揃え（text・cells・表の列）。 */
  horizontalAlign: 'left',
  /** 文字の縦方向の揃え（text）と、row の子の縦方向の揃え。 */
  verticalAlign: 'top',
  /** text が枠に収まらないときの扱い。 */
  textFit: 'wrap',
  /** 固定行数の表（fixedTable）のセルに収まらないときの扱い。 */
  fixedTableCellFit: 'shrink',
  /** text の書く向き。 */
  writingMode: 'horizontal',
  /** 縦書きでの英数字の向き。 */
  textOrientation: 'mixed',
  /** 表の罫線の引き方。 */
  tableBorders: 'all',
  /** 表のグループの見出しを太字にするか。 */
  tableGroupHeaderBold: true,
  /** line・rule の線の種類。 */
  lineStyle: 'solid',
  /** image と、表の列の画像の、枠への収め方。 */
  imageFit: 'contain',
  /** 部品を回す角度（度）。 */
  rotateDeg: 0,
  /** 下地（background）の濃さ。 */
  backgroundOpacity: 1,
  /** 日付の書式の暦。 */
  dateCalendar: 'gregorian',
} as const;
