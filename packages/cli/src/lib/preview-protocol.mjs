// プレビューのサーバ（preview-files.mjs）と画面（tools/form-preview）のあいだの約束事。
// 画面からも読み込むので、Node.js にも DOM にも依存しない。

/** 見ているフォルダの JSON ファイルの一覧を返す場所。 */
export const PREVIEW_FILES_URL = '/__preview/files';

/** 見ているフォルダのファイルを返す場所。後ろにフォルダからの相対パスを付ける。 */
export const PREVIEW_FILE_PREFIX = '/__preview/file/';

/** フォルダの中のファイルが変わったことを知らせ続ける場所（Server-Sent Events）。 */
export const PREVIEW_EVENTS_URL = '/__preview/events';
