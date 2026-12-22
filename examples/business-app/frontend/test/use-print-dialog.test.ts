import { printDocument } from '@paperloom/vue';
import { beforeEach, expect, it, vi } from 'vitest';
import { usePrintDialog } from '../src/use-print-dialog.js';

/** ブラウザの印刷画面を開けなかった理由を、どの画面でも同じように出せることを確かめる。 */

// @paperloom/vue は画面（document・.vue）を使うので、node で動かすこのテストでは置き換える。
vi.mock(import('@paperloom/vue'), () => ({ printDocument: vi.fn() }));

beforeEach(() => vi.mocked(printDocument).mockReset());

it('印刷画面を開けなければ、例外を残さずに理由を出し、次に開けたら消す', async () => {
  const { openPrintDialog, printError } = usePrintDialog();
  vi.mocked(printDocument).mockRejectedValue(new Error('すでに印刷中です'));
  await expect(openPrintDialog()).resolves.toBeUndefined();
  expect(printError.value).toBe('すでに印刷中です');

  vi.mocked(printDocument).mockResolvedValue();
  await openPrintDialog();
  expect(printError.value).toBe('');
});
