import { existsSync } from 'node:fs';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { launchChrome } from '../../packages/cli/src/lib/chrome.mjs';

/**
 * 帳票の文字を合字（ffi・fi などを1字にした字形）にしないことを Chrome で確かめる。合字にすると、1文字ずつ描く
 * Java の PDF と幅が変わり、折り返しや右揃えの位置が合わない。Chrome か書体のファイルがない環境では確かめない。
 */
const FONTS = process.env.PAPERLOOM_FONTS ?? fileURLToPath(new URL('../../fonts', import.meta.url));
const FONT_FILE = join(FONTS, 'BIZUDPGothic-Regular.ttf');

/** Chrome の起動を含むので、単体テストの既定（5秒）では足りない環境がある。 */
const CHROME_TEST_TIMEOUT_MS = 60_000;

const pageHtml = (css: string, font: string): string => `<!doctype html><html><head><style>${css}
@font-face { font-family: Test; src: url(data:font/ttf;base64,${font}); }
span { font-family: Test; font-size: 200px; display: block; width: max-content; } #split > b { display: inline-block; font-weight: 400; }</style></head><body>
<span id="plain-office">office</span><span id="plain-kerning">AVATo</span>
<div class="pl-document"><span id="office">office</span><span id="split">${[...'office'].map((letter) => `<b>${letter}</b>`).join('')}</span>
<span id="kerning">AVATo</span></div></body></html>`;

describe('合字', { timeout: CHROME_TEST_TIMEOUT_MS }, () => {
  it('帳票の中では合字にせず、字の間隔はほかを変えない', async (context) => {
    const browser = await launchChrome().catch(() => undefined);
    if (browser === undefined || !existsSync(FONT_FILE)) {
      await browser?.close();
      context.skip();
      return;
    }
    try {
      const css = await readFile(
        new URL('../../packages/vue/src/paperloom.css', import.meta.url),
        'utf8',
      );
      const font = await readFile(FONT_FILE, 'base64');
      const page = await browser.newPage();
      await page.setContent(pageHtml(css, font));
      await page.evaluate(() => document.fonts.load('200px Test'));
      const widthOf = async (id: string): Promise<number> =>
        (await page.locator(`#${id}`).boundingBox())!.width;
      const split = await widthOf('split');
      expect(await widthOf('plain-office')).toBeLessThan(split - 1);
      expect(await widthOf('office')).toBeCloseTo(split, 1);
      expect(await widthOf('kerning')).toBeCloseTo(await widthOf('plain-kerning'), 1);
    } finally {
      await browser.close();
    }
  });
});
