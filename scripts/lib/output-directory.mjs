// render-check が結果を書き出すフォルダを決める。
import { isAbsolute, join, relative, resolve } from 'node:path';

/** 帳票の id の形（英字で始まり、英数字と _ だけ）。core の identifierSchema と同じ。 */
const IDENTIFIER = /^[A-Za-z][A-Za-z0-9_]*$/;

/**
 * 出力先の下の「id-v版」のフォルダ。render-check は書き出す前にこのフォルダを空にする。
 * 帳票定義はまだ検証していない（検証は描画のときにする）ので、id と version が帳票定義の形に合わなければ
 * 名前に使わない（form・0 にする）。そのまま使うと、「../..」のような id で出力先の外のフォルダを消してしまう。
 *
 * @param {string} outRoot 出力先のフォルダ
 * @param {unknown} definition 読み込んだままの帳票定義
 * @returns {string} 書き出すフォルダ（絶対パス）
 * @throws {Error} 出力先の中でないとき（形を確かめているので起きないが、フォルダを消す前の確認として残す）
 * @example outputDirectoryOf('output/render-check', { id: 'deliveryNote', version: 2 }) // '…/output/render-check/deliveryNote-v2'
 */
export function outputDirectoryOf(outRoot, definition) {
  /** @type {{ id?: unknown, version?: unknown }} */
  const fields = typeof definition === 'object' && definition !== null ? definition : {};
  const id = typeof fields.id === 'string' && IDENTIFIER.test(fields.id) ? fields.id : 'form';
  const version =
    typeof fields.version === 'number' &&
    Number.isSafeInteger(fields.version) &&
    fields.version >= 1
      ? fields.version
      : 0;
  const root = resolve(outRoot);
  const directory = join(root, `${id}-v${version}`);
  const path = relative(root, directory);
  if (path === '' || path.startsWith('..') || isAbsolute(path)) {
    throw new Error(`出力先（${root}）の外には書き出せません：${directory}`);
  }
  return directory;
}
