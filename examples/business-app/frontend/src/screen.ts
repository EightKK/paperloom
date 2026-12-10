/**
 * 業務アプリの画面の切り替え（URL の screen）。画面ごとの指定は、それぞれの画面が URL の残りで受け取る。
 *
 * | screen | 画面 |
 * |---|---|
 * | samples（省略時） | 帳票の見本。帳票の一覧の帳票を、画面・ブラウザの印刷・サーバの PDF で見る |
 * | labels | 得意先ラベル。出荷の箱ごとに、得意先のラベルをサーバが組み立てる |
 * | shopfloor | 製造現場。工程管理票と作業指示書、別タブのモニタ |
 */

export type Screen = 'samples' | 'labels' | 'shopfloor';

export const SCREENS: readonly { readonly id: Screen; readonly title: string }[] = [
  { id: 'samples', title: '帳票の見本' },
  { id: 'labels', title: '得意先ラベル' },
  { id: 'shopfloor', title: '製造現場' },
];

/**
 * 公開用の見本（GitHub Pages など、サーバのない静的な置き場）として作ったか。
 * `vite build --mode pages` で作ったときだけ真になる。サーバが要る画面と操作を出さないために使う。
 */
export const IS_STATIC_SITE: boolean = import.meta.env.MODE === 'pages';

/** 画面の切り替えに出す画面。静的な置き場では、サーバがなくても使える帳票の見本だけにする。 */
export function screensFor(
  staticSite: boolean,
): readonly { readonly id: Screen; readonly title: string }[] {
  return staticSite ? SCREENS.filter((entry) => entry.id === 'samples') : SCREENS;
}

/** URL の screen から画面を決める。静的な置き場では、サーバが要る画面を指定されても帳票の見本にする。 */
export function screenOf(search: string, staticSite = false): Screen {
  if (staticSite) return 'samples';
  const value = new URLSearchParams(search).get('screen');
  return value === 'labels' || value === 'shopfloor' ? value : 'samples';
}

export function screenUrl(screen: Screen): string {
  return screen === 'samples' ? '?' : `?screen=${screen}`;
}
