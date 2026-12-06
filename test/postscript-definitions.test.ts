import { describe, expect, it } from 'vitest';
// @ts-expect-error 型定義のないスクリプト（scripts/lib）を読み込む
import { readPostScriptDefinitions } from '../scripts/lib/postscript-definitions.mjs';

/**
 * GS1 の AI の規則の表を読む PostScript の解釈器（scripts/lib/postscript-definitions.mjs）。
 * 知らない命令は、違う表を黙って作らずに例外にすることを確かめる。
 */
describe('readPostScriptDefinitions', () => {
  it('辞書・配列・文字列・数を def で定義する', () => {
    const definitions: Map<string, unknown> = readPostScriptDefinitions(
      '/a << /b [ (c) 1 ] >> def /d 2 3 add def',
    );
    expect(definitions).toEqual(
      new Map<string, unknown>([
        ['a', new Map([['b', ['c', 1]]])],
        ['d', 5],
      ]),
    );
  });

  it('知らない命令は例外にする', () => {
    expect(() => readPostScriptDefinitions('/a 1 roll def')).toThrow('roll');
  });

  it.each(['constructor', 'toString', 'hasOwnProperty', '__proto__', 'valueOf'])(
    'Object の持つ名前（%s）も、命令として扱わずに例外にする',
    (name) => {
      expect(() => readPostScriptDefinitions(`/a 1 ${name} def`)).toThrow(name);
    },
  );
});
