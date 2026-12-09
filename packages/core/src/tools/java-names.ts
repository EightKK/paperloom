/**
 * 生成する Java のコードで使う名前の決まり（予約語・パッケージの名前）。
 */

/** Java の予約語とリテラル。識別子（部品・パッケージの名前）に使えない。_ も Java 9 から予約語。 */
const JAVA_KEYWORDS: readonly string[] = (
  'abstract assert boolean break byte case catch char class const continue default do double else enum ' +
  'extends final finally float for goto if implements import instanceof int interface long native new ' +
  'package private protected public return short static strictfp super switch synchronized this throw ' +
  'throws transient try void volatile while true false null _'
).split(' ');

/**
 * record の部品に使えない名前。Java の予約語と、文脈で意味を持つ名前（record・var・yield）と、Object のメソッドと
 * 同じ名前（部品のアクセサが Object のメソッドと重なるので、Java の仕様で禁止されている。JLS 8.10.1）。
 * java は、生成するコードが java.util.List.of() と書くときに、パッケージの名前でなく部品と読まれないよう避ける。
 */
export const JAVA_RESERVED: ReadonlySet<string> = new Set([
  ...JAVA_KEYWORDS,
  ...'record var yield java clone finalize getClass hashCode notify notifyAll toString wait'.split(
    ' ',
  ),
]);

const PACKAGE_KEYWORDS: ReadonlySet<string> = new Set(JAVA_KEYWORDS);

/** Java の識別子（Character.isJavaIdentifierStart・isJavaIdentifierPart に当たる文字）。 */
const JAVA_IDENTIFIER = /^[\p{L}\p{Nl}\p{Sc}\p{Pc}][\p{L}\p{Nl}\p{Nd}\p{Mn}\p{Mc}\p{Sc}\p{Pc}]*$/u;

/**
 * Java のパッケージの名前か（予約語でない識別子を . でつないだもの）。生成するコードの package 文に
 * そのまま書くので、改行や ; を含む値でコードが紛れ込まないよう、使う前に確かめる。
 *
 * @example isJavaPackageName('com.example.forms') // true
 * @example isJavaPackageName('com.example.class') // false（class は予約語）
 */
export function isJavaPackageName(name: string): boolean {
  return name
    .split('.')
    .every((segment) => JAVA_IDENTIFIER.test(segment) && !PACKAGE_KEYWORDS.has(segment));
}
