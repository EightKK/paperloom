// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest';
import { monitorActionOf } from '../src/shopfloor/monitor-keys.js';

/** モニタのキー操作。ブラウザの操作（ページ内検索など）と、ボタンの操作を奪わないことを確かめる。 */
function press(
  key: string,
  init: KeyboardEventInit = {},
  target: HTMLElement = document.body,
): KeyboardEvent {
  const event = new KeyboardEvent('keydown', { key, bubbles: true, ...init });
  target.dispatchEvent(event);
  return event;
}

describe('モニタのキー操作', () => {
  it.each([
    [' ', 'togglePaging'],
    ['ArrowRight', 'nextPage'],
    ['f', 'toggleFullscreen'],
    ['F', 'toggleFullscreen'],
    ['a', undefined],
  ])('「%s」は %s', (key, action) => {
    expect(monitorActionOf(press(key))).toBe(action);
  });

  it.each([{ ctrlKey: true }, { metaKey: true }, { altKey: true }])(
    '%o と一緒に押したキーは、ブラウザに任せる',
    (modifier) => {
      expect(monitorActionOf(press('f', modifier))).toBeUndefined();
      expect(monitorActionOf(press('ArrowRight', modifier))).toBeUndefined();
    },
  );

  it('ボタンを選んでいるときの Space は、ボタンを押す操作に任せる。ほかのキーは受け付ける', () => {
    const button = document.body.appendChild(document.createElement('button'));
    expect(monitorActionOf(press(' ', {}, button))).toBeUndefined();
    expect(monitorActionOf(press('ArrowRight', {}, button))).toBe('nextPage');
    button.remove();
  });

  it('入力欄での入力は受け付けない', () => {
    const input = document.body.appendChild(document.createElement('input'));
    expect(monitorActionOf(press('f', {}, input))).toBeUndefined();
    input.remove();
  });
});
