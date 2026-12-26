// 確認用のスクリプト（render-check・print-check・compare-renderers）が開くサンプルアプリと、作例の帳票の場所。
import { access } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

/** ビルドしたサンプルアプリ（examples/business-app/frontend の dist）。 */
export const APP_DIRECTORY = fileURLToPath(
  new URL('../../examples/business-app/frontend/dist/', import.meta.url),
);

/** 作例の帳票の置き場（catalog.json・帳票定義・試し刷りのデータ・画像）。 */
export const FORMS_DIRECTORY = fileURLToPath(new URL('../../samples/', import.meta.url));

/**
 * 作例の帳票を描くときに配信へ割り当てるフォルダ（startStaticServer の mounts）。
 * ビルドした画面は dist/forms に置き場の写しを持つが、写しはビルドした時点のもの。ビルドの後に直した帳票定義や
 * データを古い写しで確かめないよう、元の置き場をそのまま配信する。
 */
export const FORMS_MOUNTS = Object.freeze({ '/forms/': FORMS_DIRECTORY });

/** サンプルアプリがビルドされていないときの説明。 */
export const APP_NOT_BUILT_MESSAGE =
  'サンプルアプリがビルドされていません。先に npm run build を実行してください';

/**
 * サンプルアプリがビルドされているか。
 *
 * @returns {Promise<boolean>} dist に index.html があれば true
 */
export function isAppBuilt() {
  return access(join(APP_DIRECTORY, 'index.html')).then(
    () => true,
    () => false,
  );
}
