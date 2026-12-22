import type { ProxyOptions } from 'vite';

/**
 * 開発サーバ（Vite）で、/api をサーバ（backend）へ中継する設定。
 * サーバを止めると、つないだままの応答（更新の知らせの Server-Sent Events）は途中で切れる。中継の処理は、それを
 * 画面の側へ伝えず、応答を開いたままにする。画面が「接続中」のまま、サーバを起動し直してもつなぎ直さなくなるので、
 * 最後まで返せなかった応答は切る。
 *
 * @param target サーバの場所（http://localhost:8080 など）
 */
export function apiProxyTo(target: string): ProxyOptions {
  return {
    target,
    configure: (proxy) => {
      proxy.on('proxyRes', (upstream, _request, response) => {
        upstream.on('close', () => {
          if (!upstream.complete) response.destroy();
        });
      });
    },
  };
}
