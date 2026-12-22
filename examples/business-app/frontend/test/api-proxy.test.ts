import { createServer as createHttpServer, type Server, type ServerResponse } from 'node:http';
import type { AddressInfo } from 'node:net';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { createServer, type ViteDevServer } from 'vite';
import { apiProxyTo } from '../api-proxy.js';

/**
 * 開発サーバ（Vite）の /api の中継。サーバを止めたら、つないだままの応答（更新の知らせ）も画面に切れたと伝える。
 * 伝わらないと、画面は「接続中」のまま、サーバを起動し直してもつなぎ直さない。
 */
describe('/api の中継', () => {
  let backend: Server;
  let vite: ViteDevServer;
  let stream: ServerResponse | undefined;
  let url: string;

  beforeEach(async () => {
    backend = createHttpServer((request, response) => {
      if (request.url === '/api/status') {
        response.end('{"pdf":true}');
        return;
      }
      stream = response;
      response.writeHead(200, { 'content-type': 'text/event-stream' });
      response.write('data: 1\n\n');
    });
    await new Promise<void>((done) => backend.listen(0, '127.0.0.1', done));
    const target = `http://127.0.0.1:${(backend.address() as AddressInfo).port}`;
    vite = await createServer({
      configFile: false,
      logLevel: 'silent',
      optimizeDeps: { noDiscovery: true },
      server: {
        host: '127.0.0.1',
        port: 0,
        ws: false,
        watch: null,
        proxy: { '/api': apiProxyTo(target) },
      },
    });
    await vite.listen();
    url = `http://127.0.0.1:${(vite.httpServer?.address() as AddressInfo).port}`;
  });

  afterEach(async () => {
    stream = undefined;
    await vite.close();
    backend.closeAllConnections();
    backend.close();
  });

  it('ふつうの応答は、最後までそのまま返す', async () => {
    const response = await fetch(`${url}/api/status`);
    expect(await response.text()).toBe('{"pdf":true}');
  });

  it('つないだままの応答がサーバの側で切れたら、画面の側も切る', async () => {
    const reader = (await fetch(`${url}/api/mes/events`)).body!.getReader();
    expect(new TextDecoder().decode((await reader.read()).value)).toBe('data: 1\n\n');
    stream?.destroy();
    await expect(reader.read()).rejects.toThrow();
  });
});
