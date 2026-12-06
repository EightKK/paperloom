package dev.paperloom.pdf.barcode;

/**
 * 符号化したバーコード。モジュール（最小の幅の単位）ごとに、黒（true）か白（false）かを持つ。
 *
 * @param kind 描き方の種類
 * @param modules 1次元バーコードは1行（バーの並び）、2次元・PDF417 は行×列。4状態のバーコードでは使わない
 * @param states 4状態のバーコード（カスタマバーコード）のバーごとの形。それ以外では空
 */
public record Barcode(Kind kind, boolean[][] modules, FourState[] states) {

  /** 描き方の種類。 */
  public enum Kind {
    /** 1次元バーコード。バーを枠の高さいっぱいに描く。 */
    LINEAR,
    /** ベアラーバー（枠）付きの1次元バーコード（ITF-14）。モジュールには左右の余白と枠を含む。 */
    BEARER,
    /** 2次元バーコード（QR・DataMatrix）。正方形のモジュールで、縦横の比を保って描く。 */
    MATRIX,
    /** 段を重ねたバーコード（PDF417）。行×列のモジュールを、枠いっぱいに引き伸ばす。 */
    STACKED,
    /** 4状態のバーコード（郵便のカスタマバーコード）。 */
    FOUR_STATE
  }

  /** 4状態のバーの形。上下の位置は、バーコードの高さを 8 とした値（上端が 0）。 */
  public enum FourState {
    /** 中央の短いバー（タイミングバー）。 */
    TRACKER(3, 5),
    /** 上に伸びるバー（ロングバー上）。 */
    ASCENDER(0, 5),
    /** 下に伸びるバー（ロングバー下）。 */
    DESCENDER(3, 8),
    /** 上下に伸びるバー（ロングバー）。 */
    FULL(0, 8);

    private final int top;
    private final int bottom;

    FourState(int top, int bottom) {
      this.top = top;
      this.bottom = bottom;
    }

    /** バーの上端（高さを 8 とした値）。 */
    public int top() {
      return top;
    }

    /** バーの下端（高さを 8 とした値）。 */
    public int bottom() {
      return bottom;
    }
  }

  /** ITF-14 の枠の太さ（モジュール）。上下の太さは高さ 36 に対する値（bwip-js の高さ 10mm のとき）。 */
  public static final int BEARER_WIDTH = 4;
  public static final int BEARER_HEIGHT_UNITS = 36;

  /** 1次元バーコード。 */
  static Barcode linear(boolean[] bars) {
    return new Barcode(Kind.LINEAR, new boolean[][] {bars}, new FourState[0]);
  }

  /** 2次元バーコード。 */
  static Barcode matrix(boolean[][] modules) {
    return new Barcode(Kind.MATRIX, modules, new FourState[0]);
  }

  public boolean isMatrix() {
    return kind == Kind.MATRIX;
  }

  /** 横のモジュールの数（moduleMm で描く幅の元）。4状態のバーコードでは 0（moduleMm は使えない）。 */
  public int widthModules() {
    return kind == Kind.FOUR_STATE ? 0 : modules[0].length;
  }

  /** 縦のモジュールの数。2次元バーコードのほかは、高さを枠に合わせるので 1。 */
  public int heightModules() {
    return kind == Kind.MATRIX ? modules.length : 1;
  }

  /** 1次元バーコードのモジュールを "1"（バー）と "0"（スペース）の文字列にする（確認用）。 */
  public String barsAsText() {
    StringBuilder text = new StringBuilder();
    for (boolean bar : modules[0]) {
      text.append(bar ? '1' : '0');
    }
    return text.toString();
  }

  /** 行×列のモジュールを、行を "/" で区切った "1"・"0" の文字列にする（確認用）。 */
  public String modulesAsText() {
    StringBuilder text = new StringBuilder();
    for (boolean[] row : modules) {
      for (boolean module : row) {
        text.append(module ? '1' : '0');
      }
      text.append('/');
    }
    return text.toString();
  }

  /** 4状態のバーを "F"（上下）・"A"（上）・"D"（下）・"T"（中央）の文字列にする（確認用）。 */
  public String statesAsText() {
    StringBuilder text = new StringBuilder();
    for (FourState state : states) {
      text.append(state.name().charAt(0));
    }
    return text.toString();
  }
}
