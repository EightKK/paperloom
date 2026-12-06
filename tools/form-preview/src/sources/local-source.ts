import { parseJsonText, type FileSource } from './file-source.js';

/**
 * 画面で開いた（選んだ・ドロップした）ファイルを読む。
 * フォルダを選んだときは、フォルダからの相対パス（webkitRelativePath）で扱い、
 * 派生定義の extends や画像の相対パスを解決できるようにする。
 * 開いたときの内容の写しなので、保存しても描き直されない。
 */
export function createLocalSource(files: readonly File[]): FileSource {
  const byPath = new Map(files.map((file) => [pathOf(file), file]));
  const urls = new Map<string, string>();
  const folders = new Set(
    files.map((file) => pathOf(file).split('/')[0]).filter((name) => name !== undefined),
  );
  return {
    name: files.length === 0 ? '（ファイルなし）' : nameOf(files, folders),
    isLive: false,
    files: [...byPath.keys()].filter((path) => path.endsWith('.json')).sort(),
    async readJson(path) {
      const file = byPath.get(path);
      if (file === undefined) {
        throw new Error(`${path} が開いたファイルの中にありません`);
      }
      return parseJsonText(await file.text(), path);
    },
    assetUrl(path) {
      const file = byPath.get(path);
      if (file === undefined) return undefined;
      let url = urls.get(path);
      if (url === undefined) {
        url = URL.createObjectURL(file);
        urls.set(path, url);
      }
      return url;
    },
    dispose() {
      urls.forEach((url) => URL.revokeObjectURL(url));
      urls.clear();
    },
  };
}

function pathOf(file: File): string {
  return file.webkitRelativePath === '' ? file.name : file.webkitRelativePath;
}

function nameOf(files: readonly File[], folders: ReadonlySet<string>): string {
  const isFolder = files.some((file) => file.webkitRelativePath !== '');
  return isFolder
    ? `開いたフォルダ：${[...folders].join('、')}`
    : `開いたファイル ${files.length} 件`;
}
