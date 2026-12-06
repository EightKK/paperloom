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

export function screenOf(search: string): Screen {
  const value = new URLSearchParams(search).get('screen');
  return value === 'labels' || value === 'shopfloor' ? value : 'samples';
}

export function screenUrl(screen: Screen): string {
  return screen === 'samples' ? '?' : `?screen=${screen}`;
}
