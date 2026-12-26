/**
 * プレビューのサーバと画面のあいだの約束事。URL は、CLI のサーバと共通なので packages/cli に書く。
 */
import {
  PREVIEW_EVENTS_URL,
  PREVIEW_FILE_PREFIX,
  PREVIEW_FILES_URL,
} from '../../../../packages/cli/src/lib/preview-protocol.mjs';

export { PREVIEW_EVENTS_URL, PREVIEW_FILES_URL };

/** 一覧の応答。files はフォルダからの相対パス（区切りは常に /）。 */
export interface PreviewFileList {
  readonly root: string;
  readonly files: readonly string[];
}

/** 相対パスを URL にする。フォルダ名や日本語のファイル名を、区切りの / を残してエスケープする。 */
export function previewFileUrl(path: string): string {
  return PREVIEW_FILE_PREFIX + path.split('/').map(encodeURIComponent).join('/');
}
