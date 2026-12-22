/** モニタのキー操作で行うこと。 */
export type MonitorAction = 'togglePaging' | 'nextPage' | 'toggleFullscreen';

const ACTIONS: ReadonlyMap<string, MonitorAction> = new Map([
  [' ', 'togglePaging'],
  ['ArrowRight', 'nextPage'],
  ['f', 'toggleFullscreen'],
  ['F', 'toggleFullscreen'],
]);

/**
 * 押したキーで行うこと。Space はページ送りの一時停止、→ は次のページ、F は全画面。モニタの操作でなければ undefined。
 *
 * 画面のどこでも受け付けるので、ブラウザと部品の操作を奪わないよう、次のときは何もしない。
 * - Ctrl・Cmd・Alt と一緒に押したとき（Ctrl+F のページ内検索など）
 * - 入力欄で押したとき
 * - ボタンを選んで Space を押したとき（ボタンを押す操作）
 */
export function monitorActionOf(event: KeyboardEvent): MonitorAction | undefined {
  if (event.ctrlKey || event.metaKey || event.altKey) return undefined;
  if (event.target instanceof HTMLInputElement) return undefined;
  if (event.key === ' ' && event.target instanceof HTMLButtonElement) return undefined;
  return ACTIONS.get(event.key);
}
