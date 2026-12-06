/**
 * ファイルの置き場の中の相対パス（区切りは /）を扱う。
 * 派生定義の extends や画像の src は、ファイルからの相対パスで書かれているため。
 */

/** パスのフォルダ部分。フォルダの直下のファイルなら空文字。 */
export function directoryOf(path: string): string {
  const index = path.lastIndexOf('/');
  return index < 0 ? '' : path.slice(0, index);
}

/** パスのファイル名。 */
export function fileNameOf(path: string): string {
  return path.slice(path.lastIndexOf('/') + 1);
}

/**
 * フォルダから相対パスをたどった先。置き場の外（.. で上に出すぎる）や URL なら undefined。
 *
 * @example joinPath('forms/definitions', '../images/logo.png') // 'forms/images/logo.png'
 */
export function joinPath(directory: string, reference: string): string | undefined {
  if (/^[a-z][a-z0-9+.-]*:/i.test(reference) || reference.startsWith('/')) {
    return undefined;
  }
  const parts = directory === '' ? [] : directory.split('/');
  for (const part of reference.split('/')) {
    if (part === '' || part === '.') continue;
    if (part !== '..') {
      parts.push(part);
    } else if (parts.pop() === undefined) {
      return undefined;
    }
  }
  return parts.join('/');
}
