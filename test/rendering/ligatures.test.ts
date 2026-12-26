import { existsSync } from 'node:fs';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { launchChrome } from '../../packages/cli/src/lib/chrome.mjs';

/**
 * 帳票の文字を、合字（ffi・fi などを1字にした字形）にせず、字の組み合わせで間を詰めない（カーニングしない）ことを
 * Chrome で確かめる。どちらも、1文字ずつ描く Java の PDF と幅が変わり、折り返し・右揃えの位置や、枠に合わせて
 * 縮める大きさが合わなくなる。Chrome か書体のファイルがない環境では確かめない。
 */
const FONTS = process.env.PAPERLOOM_FONTS ?? fileURLToPath(new URL('../../fonts', import.meta.url));

/** 書体と、その書体が合字か字間の情報を持つ文字。 */
const CASES = [
  { name: '合字', file: 'BIZUDPGothic-Regular.ttf', text: 'office' },
  { name: 'カーニング（oldmincho）', file: 'ZenOldMincho-Regular.ttf', text: 'AVATAR' },
  { name: 'カーニング（rounded）', file: 'ZenMaruGothic-Regular.ttf', text: 'AVATAR' },
];

/** Chrome の起動を含むので、単体テストの既定（5秒）では足りない環境がある。 */
const CHROME_TEST_TIMEOUT_MS = 60_000;

const pageHtml = (
  css: string,
  font: string,
  text: string,
): string => `<!doctype html><html><head><style>${css}
@font-face { font-family: Test; src: url(data:font/ttf;base64,${font}); }
span { font-family: Test; font-size: 200px; display: block; width: max-content; } #split > b { display: inline-block; font-weight: 400; }</style></head><body>
<span id="plain">${text}</span>
<div class="pl-document"><span id="text">${text}</span><span id="split">${[...text].map((letter) => `<b>${letter}</b>`).join('')}</span></div></body></html>`;

describe('字の組み合わせで変わる幅', { timeout: CHROME_TEST_TIMEOUT_MS }, () => {
  it.for(CASES)('帳票の中では使わず、1文字ずつの幅の合計にする：$name', async (target, context) => {
    const fontFile = join(FONTS, target.file);
    const browser = await launchChrome().catch(() => undefined);
    if (browser === undefined || !existsSync(fontFile)) {
      await browser?.close();
      context.skip();
      return;
    }
    try {
      const css = await readFile(
        new URL('../../packages/vue/src/paperloom.css', import.meta.url),
        'utf8',
      );
      const page = await browser.newPage();
      await page.setContent(pageHtml(css, await readFile(fontFile, 'base64'), target.text));
      await page.evaluate(() => document.fonts.load('200px Test'));
      const widthOf = async (id: string): Promise<number> =>
        (await page.locator(`#${id}`).boundingBox())!.width;
      const split = await widthOf('split');
      // 帳票の外では幅が変わる書体と文字で確かめていること。
      expect(await widthOf('plain')).toBeLessThan(split - 1);
      expect(await widthOf('text')).toBeCloseTo(split, 1);
    } finally {
      await browser.close();
    }
  });
});
