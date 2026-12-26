import { readFile } from 'node:fs/promises';
import { describe, expect, it } from 'vitest';
import { countPdfPages, launchChrome } from '../../packages/cli/src/lib/chrome.mjs';

/**
 * 印刷用のスタイル（@paperloom/vue の paperloom.css）で、描ける領域の下端に置いた部品が欠けないことを
 * Chrome で確かめる。印刷時は白紙のページを防ぐために描ける領域をわずかに低くするが、切り抜く範囲まで
 * 低くすると、定義上は収まる下端の罫線や枠が欠ける。Chrome がない環境では確かめない。
 *
 * 切り抜かれた部分は当たり判定（elementFromPoint）にも出ないので、それで描かれる範囲を調べる
 * （画像の画素で比べると、画素の境目への丸めで結果が揺れるため）。
 *
 * 描ける領域からはみ出した部品（render.page_overflow）があっても、用紙1枚を1ページに印刷することも確かめる。
 * はみ出しが次のページを作ると、1件1枚の発行で枚数が件数と合わなくなる（Java の PDF は1枚で、はみ出しを切る）。
 */
const CONTENT_HEIGHT_MM = 40;
const PX_PER_MM = 96 / 25.4;

const EDGE_CONTENT = `<div id="edge" style="position:absolute;left:0;top:${CONTENT_HEIGHT_MM - 1}mm;width:40mm;height:1mm;background:#000"></div>
<div id="over" style="position:absolute;left:50mm;top:${CONTENT_HEIGHT_MM - 1}mm;width:40mm;height:3mm;background:#000"></div>`;

/** 高さ 10mm の stack に、高さ 6mm の文字を3つ並べる（外部のレビューの再現。最後の文字は描ける領域の下に出る）。 */
const STACK_CONTENT = `<div class="pl-stack" style="position:absolute;left:0;top:${CONTENT_HEIGHT_MM - 10}mm;width:80mm;height:10mm;gap:0.5mm">
<div class="pl-text" style="flex:0 0 auto;height:6mm">LOT_076</div>
<div class="pl-text" style="flex:0 0 auto;height:6mm">LOT_077</div>
<div class="pl-text" style="flex:0 0 auto;height:6mm">FINAL_LOT_078</div></div>`;

const SHEET_HTML = (
  content: string,
) => `<section class="pl-sheet pl-sheet--paged" style="--pl-paper-width:100mm;--pl-paper-height:50mm;--pl-paper-margin:5mm;--pl-content-width:90mm;--pl-content-height:${CONTENT_HEIGHT_MM}mm">
<div class="pl-sheet__content">${content}</div></section>`;

const PAGE_HTML = (
  css: string,
  sheets: readonly string[],
) => `<!doctype html><html><head><style>${css}
@page { size: 100mm 50mm; margin: 5mm; } body { margin: 0; }</style></head><body>
<div class="pl-document">${sheets.map(SHEET_HTML).join('')}</div></body></html>`;

function readCss(): Promise<string> {
  return readFile(new URL('../../packages/vue/src/paperloom.css', import.meta.url), 'utf8');
}

/**
 * 1件あたりの待ち時間。Chrome の起動と PDF の出力を含むので、単体テストの既定（5秒）では、起動の遅い環境
 * （CI の新しいマシン）で足りない。手元では1件 1秒ほど。
 */
const CHROME_TEST_TIMEOUT_MS = 60_000;

describe('印刷用のスタイル', { timeout: CHROME_TEST_TIMEOUT_MS }, () => {
  it('描ける領域の下端までは描き、その外は切る', async (context) => {
    const browser = await launchChrome().catch(() => undefined);
    if (browser === undefined) {
      context.skip();
      return;
    }
    try {
      const page = await browser.newPage();
      await page.setContent(PAGE_HTML(await readCss(), [EDGE_CONTENT]));
      await page.emulateMedia({ media: 'print' });
      const top = (await page.locator('.pl-sheet__content').boundingBox())!.y;
      const hitAt = (xMm: number, yMm: number) =>
        page.evaluate(
          ([x, y]: readonly [number, number]) => document.elementFromPoint(x, y)?.id ?? '',
          [xMm * PX_PER_MM + 1, top + yMm * PX_PER_MM] as const,
        );
      // 下端から 0.1mm 上（印刷時に低くした 0.3mm の中）は描く。
      expect(await hitAt(10, CONTENT_HEIGHT_MM - 0.1)).toBe('edge');
      // 描ける領域から 0.5mm 下にはみ出した部分は、画面と同じく切る。
      expect(await hitAt(60, CONTENT_HEIGHT_MM - 0.5)).toBe('over');
      expect(await hitAt(60, CONTENT_HEIGHT_MM + 0.5)).not.toBe('over');
    } finally {
      await browser.close();
    }
  });

  it('描ける領域からはみ出した部品があっても、用紙1枚を1ページに印刷する', async (context) => {
    const browser = await launchChrome().catch(() => undefined);
    if (browser === undefined) {
      context.skip();
      return;
    }
    try {
      const page = await browser.newPage();
      const sheets = [STACK_CONTENT, EDGE_CONTENT, STACK_CONTENT];
      await page.setContent(PAGE_HTML(await readCss(), sheets));
      const pdf = await page.pdf({ preferCSSPageSize: true });
      expect(countPdfPages(pdf)).toBe(sheets.length);
    } finally {
      await browser.close();
    }
  });
});
