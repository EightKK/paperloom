// 消してから書くフォルダと、消してはならないフォルダが重なっていないかの確認。
import { realpath } from 'node:fs/promises';
import { basename, dirname, isAbsolute, join, relative, resolve, sep } from 'node:path';

/**
 * 2つのフォルダが、同じか、一方が他方の中にあるか。リンクはたどった先で比べる。まだないフォルダも調べられる。
 *
 * @param {string} a フォルダ
 * @param {string} b フォルダ
 * @returns {Promise<boolean>}
 * @example await foldersOverlap('output/approved', 'output') // true
 */
export async function foldersOverlap(a, b) {
  const [first, second] = [await realPathOf(resolve(a)), await realPathOf(resolve(b))];
  return isInside(first, second) || isInside(second, first);
}

/**
 * @param {string} parent
 * @param {string} child
 * @returns {boolean} child が、parent と同じか、その中にあるか
 */
function isInside(parent, child) {
  const path = relative(parent, child);
  return path !== '..' && !path.startsWith(`..${sep}`) && !isAbsolute(path);
}

/**
 * リンクをたどった場所。まだない部分は、名前をそのまま付ける。
 *
 * @param {string} path 絶対パス
 * @returns {Promise<string>}
 */
async function realPathOf(path) {
  try {
    return await realpath(path);
  } catch (error) {
    const isMissing = error instanceof Error && 'code' in error && error.code === 'ENOENT';
    if (!isMissing || dirname(path) === path) throw error;
    return join(await realPathOf(dirname(path)), basename(path));
  }
}
