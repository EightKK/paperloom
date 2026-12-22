import { afterEach, expect, it, vi } from 'vitest';
import { connectServerSource } from '../src/sources/server-source.js';

/**
 * 開発サーバのフォルダを読む。保存の知らせのたびにつなぎ直すので、画像の URL もつなぐたびに変え、
 * 差し替えた画像や、後から置いた画像を読み直させる（同じ URL のままだと、ブラウザは読み直さない）。
 */
afterEach(() => vi.unstubAllGlobals());

it('画像の URL は、同じ接続では同じで、つなぎ直すと変わる', async () => {
  vi.stubGlobal('fetch', async () => Response.json({ root: '/forms', files: [] }));
  const first = await connectServerSource();
  const second = await connectServerSource();
  const url = first?.assetUrl('images/ロゴ.svg');
  expect(url).toMatch(/^\/__preview\/file\/images\/%E3%83%AD%E3%82%B4\.svg\?/);
  expect(first?.assetUrl('images/ロゴ.svg')).toBe(url);
  expect(second?.assetUrl('images/ロゴ.svg')).not.toBe(url);
});
