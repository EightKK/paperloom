// 帳票の一覧（catalog.json）のあるフォルダを探す。render-check（画像の起点を決める）と form-preview（開いたフォルダの
// 外にあるカタログを知らせる）が、同じたどり方をするように1か所に置く。
import { statSync } from 'node:fs';
import { dirname, join } from 'node:path';

/**
 * directory から上にたどり、catalog.json のある最初のフォルダを返す（directory 自身も含む）。
 *
 * @param {string} directory たどり始めるフォルダ（絶対パス）
 * @returns {string | undefined} catalog.json のあるフォルダ。ドライブの最上位まで見つからなければ undefined
 * @example findCatalogDirectory('C:/repo/examples/business-app/forms/definitions') // 'C:/repo/examples/business-app/forms'
 */
export function findCatalogDirectory(directory) {
  for (let current = directory; ; current = dirname(current)) {
    if (statSync(join(current, 'catalog.json'), { throwIfNoEntry: false })?.isFile() === true) {
      return current;
    }
    if (dirname(current) === current) return undefined;
  }
}
