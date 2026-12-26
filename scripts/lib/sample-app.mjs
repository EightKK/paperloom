// 確認用のスクリプト（render-check・print-check・compare-renderers）が開くサンプルアプリの場所と、
// 1つの帳票を描画して PDF にするまでの手順。3つのスクリプトで待ち方や読み込みの失敗の扱いがずれないよう、1か所に置く。
import { access } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { readIssues } from './chrome.mjs';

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

/** 描画の完了か、読み込みの失敗を待つ時間（ミリ秒）。長い帳票（数十ページ）でも収まる長さ。 */
const RENDER_TIMEOUT_MS = 20_000;

/** 描画が終わった帳票。 */
const READY_SELECTOR = '.pl-document[data-pl-ready="true"]';
/** 帳票定義・印字データの検証で止まったときと、ファイルを読み込めなかったときの表示。 */
const FAILED_SELECTOR = '[data-load-state="invalid"], .load-error';

/** 描画の記録（URL に trace=1 を付けたときに、帳票の見本の画面が出す。examples/…/samples/render-trace.ts）。 */
const TRACE_SELECTOR = '.render-trace';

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

/**
 * サンプルアプリの URL を開き、描画が終わったら PDF にする。検証で止まったときや読み込めなかったときは、
 * 時間切れまで待たずに、その時点の検証結果と失敗の説明を返す（PDF はなし）。
 * 背景のグラフィックを印刷しない設定（ブラウザの既定）で PDF にし、塗りがそれでも出ることを確かめられるようにする。
 *
 * @param {import('playwright-core').Page} page Chrome のページ
 * @param {string} url 開く URL（問い合わせで帳票とデータを指定する）
 * @returns {Promise<{ issues: import('./chrome.mjs').ScreenIssue[], loadError: string, pdf: Buffer | undefined }>}
 *   検証結果と描画の診断、読み込みの失敗の説明（なければ空）、PDF（描けなかったときは undefined）
 * @example const { pdf } = await renderAppPage(page, `${url}?form=itemLabel&version=1&dataset=batch`);
 */
export async function renderAppPage(page, url) {
  await page.goto(url);
  await page.waitForSelector(`${READY_SELECTOR}, ${FAILED_SELECTOR}`, {
    timeout: RENDER_TIMEOUT_MS,
  });
  const issues = await readIssues(page);
  const loadError = (await page.locator('.load-error').allInnerTexts()).join(' ');
  const isRendered = (await page.locator(READY_SELECTOR).count()) > 0;
  const pdf = isRendered
    ? await page.pdf({ preferCSSPageSize: true, printBackground: false })
    : undefined;
  return { issues, loadError, pdf };
}

/**
 * 開いている帳票の描画の記録を読む。renderAppPage で、URL の問い合わせに trace=1 を付けて開いた後に呼ぶ。
 *
 * @param {import('playwright-core').Page} page Chrome のページ
 * @returns {Promise<unknown>} 記録（schema/render-trace.schema.json の形。検証はしていない）
 * @example const trace = await readRenderTrace(page);
 */
export async function readRenderTrace(page) {
  const element = page.locator(TRACE_SELECTOR);
  await element.waitFor({ state: 'attached', timeout: RENDER_TIMEOUT_MS });
  return JSON.parse((await element.textContent()) ?? '');
}
