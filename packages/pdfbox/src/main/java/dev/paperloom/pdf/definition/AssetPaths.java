package dev.paperloom.pdf.definition;

import java.util.regex.Pattern;

/**
 * 画像の相対パスの形（core の ASSET_PATH_PATTERN と同じ。帳票定義の src は JSON Schema の pattern で、印字データの値は
 * ここで確かめる）。「..」で上の階層をたどることや、URL の指定は認めない（開発標準 11章）。
 *
 * <p>階層ごとの組の繰り返しでは書かない。Java の正規表現は組の繰り返しを再帰で調べるので、階層の深いパスで
 * StackOverflowError になる。
 */
public final class AssetPaths {

  private static final Pattern PATTERN =
      Pattern.compile("^(?![.\\/])(?!.*\\/[.\\/])[A-Za-z0-9_.\\/-]*[A-Za-z0-9_.-]\\.(?:[Pp][Nn][Gg]|[Jj][Pp][Ee]?[Gg]|[Ww][Ee][Bb][Pp]|[Ss][Vv][Gg])$");

  private AssetPaths() {}

  /** 画像の相対パスの形か。 */
  public static boolean isAssetPath(String path) {
    return PATTERN.matcher(path).matches();
  }
}
