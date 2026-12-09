import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { countPdfPages, launchChrome, withAppInChrome } from '../scripts/lib/chrome.mjs';
import { APP_DIRECTORY, isAppBuilt, renderAppPage } from '../scripts/lib/sample-app.mjs';
import { mountedFileUrl } from '../scripts/lib/static-server.mjs';

/**
 * 大きさの決まった帳票で、描ける領域（ラベル用紙では1面）からはみ出した部品を、ブラウザの描画の診断が
 * render.page_overflow で知らせ、印刷しても用紙1枚が1ページのままであることを、Chrome でサンプルアプリを開いて確かめる。
 * 帳票定義・印字データ・期待値（test/page-overflow/cases.json）は、Java のテスト（PageOverflowTest）も読む。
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

/** Chrome を起動できるか。起動できなければ（Chrome のない環境）確かめない。 */
async function canLaunchChrome(): Promise<boolean> {
  const browser = await launchChrome().catch(() => undefined);
  await browser?.close();
  return browser !== undefined;
}

describe.skipIf(!(await isAppBuilt()))('描ける領域からはみ出した部品（Chrome）', () => {
  it.for(cases)('$name', async (testCase, context) => {
    if (!(await canLaunchChrome())) {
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
      (page, url) => renderAppPage(page, `${url}?${query.toString()}`),
    );
    expect(loadError).toBe('');
    expect(issues).toEqual(testCase.issues);
    expect(pdf === undefined ? 0 : countPdfPages(pdf)).toBe(testCase.pages);
  });
});
