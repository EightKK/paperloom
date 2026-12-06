import type { TextComponent } from '@paperloom/core';

type TextCells = NonNullable<TextComponent['cells']>;

/**
 * 桁枠に入れる文字の並び。枠より文字が少ないときは、align の側から詰めて残りを空にする。
 * 枠より多いときは切らずにすべて返す（はみ出しとして診断に出す）。
 */
export function cellCharacters(text: string, cells: TextCells): string[] {
  const characters = Array.from(text);
  const blanks = Array.from({ length: Math.max(cells.count - characters.length, 0) }, () => '');
  return cells.align === 'right' ? [...blanks, ...characters] : [...characters, ...blanks];
}

/** 枠の区切り線の x 座標（mm）。外枠は含まない。 */
export function cellDividersMm(widthMm: number, count: number): number[] {
  return Array.from({ length: count - 1 }, (_, index) => (widthMm / count) * (index + 1));
}
