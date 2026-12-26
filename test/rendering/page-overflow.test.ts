import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import {
  countPdfPages,
  launchChrome,
  withAppInChrome,
} from '../../packages/cli/src/lib/chrome.mjs';
import { APP_DIRECTORY, isAppBuilt } from '../../scripts/lib/sample-app.mjs';
import { renderFormPage } from '../../packages/cli/src/lib/form-page.mjs';
import { mountedFileUrl } from '../../packages/cli/src/lib/static-server.mjs';

/**
 * 大きさの決まった帳票で、描ける領域（ラベル用紙では1面）からはみ出した部品を、ブラウザの描画の診断が
 * render.page_overflow で知らせ、印刷しても用紙1枚が1ページのままであることを、Chrome でサンプルアプリを開いて確かめる。
 * 帳票定義・印字データ・期待値（test/rendering/page-overflow/cases.json）は、Java のテスト（PageOverflowTest）も読む。
 * ビルドした画面と Chrome があるときだけ確かめる（npm run check はビルドしてからテストする）。
 */

const DIRECTORY = fileURLToPath(new URL('page-overflow/', import.meta.url));
/** サンプルアプリの配信で、DIRECTORY を割り当てる URL の先頭部分。 */
const PREFIX = '/page-overflow/';

interface PageOverflowCase {
  readonly name: string;
  readonly definition: string;
  readonly data: string;
  readonly pages: number;
  readonly issues: readonly { severity: string; code: string; path: string; message: string }[];
}

const { cases } = JSON.parse(
  await readFile(new URL('page-overflow/cases.json', import.meta.url), 'utf8'),
) as { cases: PageOverflowCase[] };

/**
 * 1件あたりの待ち時間。Chrome の起動・画面の読み込み・PDF の出力を含むので、単体テストの既定（5秒）では、
 * 起動の遅い環境（CI の新しいマシン）で足りない。手元では1件 1秒ほど。
 */
const CHROME_TEST_TIMEOUT_MS = 60_000;

/** Chrome を起動できるか。起動できなければ（Chrome のない環境）確かめない。ファイルごとに1回だけ確かめる。 */
const canLaunchChrome = launchChrome().then(
  async (browser) => {
    await browser.close();
    return true;
  },
  () => false,
);

describe.skipIf(!(await isAppBuilt()))('描ける領域からはみ出した部品（Chrome）', () => {
  it.for(cases)('$name', { timeout: CHROME_TEST_TIMEOUT_MS }, async (testCase, context) => {
    if (!(await canLaunchChrome)) {
      context.skip();
      return;
    }
    const query = new URLSearchParams({
      definition: mountedFileUrl(PREFIX, testCase.definition),
      data: mountedFileUrl(PREFIX, testCase.data),
    });
    const { issues, loadError, pdf } = await withAppInChrome(
      APP_DIRECTORY,
      { [PREFIX]: DIRECTORY },
      (page, url) => renderFormPage(page, `${url}?${query.toString()}`),
    );
    expect(loadError).toBe('');
    expect(issues).toEqual(testCase.issues);
    expect(pdf === undefined ? 0 : countPdfPages(pdf)).toBe(testCase.pages);
  });
});
