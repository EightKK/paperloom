import { parseJsonText, type FileSource } from './file-source.js';
import { PREVIEW_FILES_URL, previewFileUrl, type PreviewFileList } from './preview-protocol.js';

/** つないだ回数。画像の URL に付ける。 */
let connectionCount = 0;

/**
 * 開発サーバ（npm run form-preview）が見ているフォルダを読む。
 * サーバがない（ビルドした画面を静的に開いた）ときは undefined を返し、画面でファイルを開いてもらう。
 */
export async function connectServerSource(): Promise<FileSource | undefined> {
  const list = await fetchFileList();
  if (list === undefined) {
    return undefined;
  }
  connectionCount += 1;
  // ファイルを保存するたびにつなぎ直すので、画像の URL も変えて読み直させる。同じ URL のままだと、差し替えた画像を
  // ブラウザが読み直さず、後から置いた画像も「画像なし」のままになる。
  const version = connectionCount;
  return {
    name: list.root,
    isLive: true,
    files: list.files,
    async readJson(path) {
      const response = await fetch(previewFileUrl(path), { cache: 'no-store' });
      if (!response.ok) {
        throw new Error(`${path} を読み込めません（HTTP ${response.status}）`);
      }
      return parseJsonText(await response.text(), path);
    },
    assetUrl: (path) => `${previewFileUrl(path)}?v=${version}`,
    dispose: () => undefined,
  };
}

async function fetchFileList(): Promise<PreviewFileList | undefined> {
  try {
    const response = await fetch(PREVIEW_FILES_URL, { cache: 'no-store' });
    if (!response.ok) return undefined;
    const body: unknown = await response.json();
    return isFileList(body) ? body : undefined;
  } catch {
    return undefined;
  }
}

function isFileList(value: unknown): value is PreviewFileList {
  if (typeof value !== 'object' || value === null) return false;
  const { root, files } = value as Record<string, unknown>;
  return (
    typeof root === 'string' &&
    Array.isArray(files) &&
    files.every((file) => typeof file === 'string')
  );
}
