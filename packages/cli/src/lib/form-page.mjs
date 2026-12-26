// 帳票を描く画面を Chrome で開き、描画を待って PDF と記録を取り出す。画面は、配布する CLI では packages/cli/web、
// リポジトリの確認のコマンドでは作例の帳票の見本（examples/business-app）。どちらも同じ目印（属性と class）を出す。
import { readIssues } from './chrome.mjs';

/** 描画の完了か、読み込みの失敗を待つ時間（ミリ秒）。長い帳票（数十ページ）でも収まる長さ。 */
const RENDER_TIMEOUT_MS = 20_000;

/** 描画が終わった帳票。 */
const READY_SELECTOR = '.pl-document[data-pl-ready="true"]';
/** 帳票定義・印字データの検証で止まったときと、ファイルを読み込めなかったときの表示。 */
const FAILED_SELECTOR = '[data-load-state="invalid"], .load-error';

/** 描画の記録（URL に trace=1 を付けたときに、画面が出す）。 */
const TRACE_SELECTOR = '.render-trace';

/**
 * 帳票を描く画面の URL を開き、描画が終わったら PDF にする。検証で止まったときや読み込めなかったときは、
 * 時間切れまで待たずに、その時点の検証結果と失敗の説明を返す（PDF はなし）。
 * 背景のグラフィックを印刷しない設定（ブラウザの既定）で PDF にし、塗りがそれでも出ることを確かめられるようにする。
 *
 * @param {import('playwright-core').Page} page Chrome のページ
 * @param {string} url 開く URL（問い合わせで帳票とデータを指定する）
 * @returns {Promise<{ issues: import('./chrome.mjs').ScreenIssue[], loadError: string, pdf: Buffer | undefined }>}
 *   検証結果と描画の診断、読み込みの失敗の説明（なければ空）、PDF（描けなかったときは undefined）
 * @example const { pdf } = await renderFormPage(page, `${url}?form=itemLabel&version=1&dataset=batch`);
 */
export async function renderFormPage(page, url) {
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
 * 開いている帳票の描画の記録を読む。renderFormPage で、URL の問い合わせに trace=1 を付けて開いた後に呼ぶ。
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
