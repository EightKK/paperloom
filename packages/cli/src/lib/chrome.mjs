// 確認用のスクリプトが使う Chrome の起動と、PDF の扱い。
import { chromium } from 'playwright-core';
import { startStaticServer } from './static-server.mjs';

/**
 * @typedef {object} ScreenIssue サンプルアプリの画面に出た、検証結果か描画の診断の1件
 * @property {string} severity error か warning
 * @property {string} code 検証結果のコード
 * @property {string} path 場所（JSON Pointer）
 * @property {string} message 説明
 * @property {string} [componentId] 部品の id（部品に id があるときだけ）
 * @property {{ file: string, path: string }} [source] 共通部品のファイルとその中の場所（共通部品の中の問題のときだけ）
 */

/**
 * root のファイル（ビルドした画面）を静的サーバーで配信し、Chrome で開いたページを callback に渡す。
 * 終わったら、途中で失敗したときも、Chrome とサーバーの両方を閉じる。Chrome を起動できなかったときに
 * サーバーだけが残ると、エラーを受け止めて終了コードを決めるスクリプトが、いつまでも終わらなくなるため。
 *
 * @template T
 * @param {string} root 配信するフォルダ
 * @param {Readonly<Record<string, string>>} mounts URL の先頭部分ごとに割り当てるフォルダ（startStaticServer と同じ）
 * @param {(page: import('playwright-core').Page, url: string) => Promise<T>} callback ページと、配信の URL を受け取る
 * @returns {Promise<T>} callback の結果
 * @example await withAppInChrome(APP_DIRECTORY, {}, (page, url) => page.goto(url))
 */
export async function withAppInChrome(root, mounts, callback) {
  const { server, url } = await startStaticServer(root, mounts);
  try {
    const browser = await launchChrome();
    try {
      return await callback(await browser.newPage(), url);
    } finally {
      await browser.close();
    }
  } finally {
    server.close();
    // 読み込みの途中で失敗したときに残る接続も閉じ、プロセスが終われるようにする。
    server.closeAllConnections();
  }
}

/**
 * Chrome を起動する。次の順に探す。
 * 1. 環境変数 CHROME_PATH に書いた場所
 * 2. この PC に入っている Google Chrome（Windows・Mac・Linux の標準の場所）
 * 3. Microsoft Edge
 * 4. /usr/bin/google-chrome
 *
 * @returns {Promise<import('playwright-core').Browser>} 起動した Chrome
 * @throws {Error} どれも起動できなかったとき
 */
export async function launchChrome() {
  if (process.env.CHROME_PATH) {
    return chromium.launch({ executablePath: process.env.CHROME_PATH });
  }
  const attempts = [
    () => chromium.launch({ channel: 'chrome' }),
    () => chromium.launch({ channel: 'msedge' }),
    () => chromium.launch({ executablePath: '/usr/bin/google-chrome' }),
  ];
  for (const attempt of attempts) {
    const browser = await attempt().catch(() => undefined);
    if (browser !== undefined) return browser;
  }
  throw new Error(
    'Chrome か Edge が見つかりません。環境変数 CHROME_PATH に chrome.exe などの場所を指定してください',
  );
}

/**
 * PDF の中のページの数を数える（/Type /Pages は除く）。
 *
 * @param {Uint8Array} bytes PDF
 * @returns {number} ページ数
 */
export function countPdfPages(bytes) {
  return (
    Buffer.from(bytes)
      .toString('latin1')
      .match(/\/Type\s*\/Page(?![s\w])/g) ?? []
  ).length;
}

/**
 * サンプルアプリの画面から、検証結果と診断を読み取る。
 * 一覧の各項目は data-severity・data-code・data-path・data-message を持つ（画面がいつも付ける）。
 * 部品の id が分かる項目だけ、data-component-id も、共通部品の中の問題だけ data-source-file・data-source-path も持つ。
 *
 * @param {import('playwright-core').Page} page サンプルアプリを開いたページ
 * @returns {Promise<ScreenIssue[]>} 検証結果と診断
 */
export function readIssues(page) {
  return page.$$eval('.issue', (items) =>
    items.map((item) => ({
      severity: item.dataset.severity ?? '',
      code: item.dataset.code ?? '',
      path: item.dataset.path ?? '',
      message: item.dataset.message ?? '',
      ...(item.dataset.componentId ? { componentId: item.dataset.componentId } : {}),
      ...(item.dataset.sourceFile
        ? { source: { file: item.dataset.sourceFile, path: item.dataset.sourcePath ?? '' } }
        : {}),
    })),
  );
}
