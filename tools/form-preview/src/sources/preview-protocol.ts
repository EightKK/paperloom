/**
 * プレビューの開発サーバ（server/preview-files.ts）と画面のあいだの約束事。
 * サーバと画面の両方から読み込むので、Node.js にも DOM にも依存しない。
 */

/** 見ているフォルダの JSON ファイルの一覧を返す場所。 */
export const PREVIEW_FILES_URL = '/__preview/files';

/** 見ているフォルダのファイルを返す場所。後ろにフォルダからの相対パスを付ける。 */
export const PREVIEW_FILE_PREFIX = '/__preview/file/';

/** フォルダの中のファイルが変わったときに、サーバが画面へ送るイベントの名前。 */
export const PREVIEW_CHANGE_EVENT = 'paperloom-preview:change';

/** 一覧の応答。files はフォルダからの相対パス（区切りは常に /）。 */
export interface PreviewFileList {
  readonly root: string;
  readonly files: readonly string[];
}

/** 変更の通知。path はフォルダからの相対パス。 */
export interface PreviewChange {
  readonly path: string;
}

/** 相対パスを URL にする。フォルダ名や日本語のファイル名を、区切りの / を残してエスケープする。 */
export function previewFileUrl(path: string): string {
  return PREVIEW_FILE_PREFIX + path.split('/').map(encodeURIComponent).join('/');
}
