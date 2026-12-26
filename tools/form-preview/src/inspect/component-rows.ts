import type { OverlayItem } from './measure-sheet.js';
import { isStructural, overlayKindOf } from './overlay-label.js';
import {
  countCharacters,
  formatCapacity,
  formatCharacterCount,
  type CharacterCount,
} from './text-capacity.js';

/**
 * 部品一覧の表の1行。同じ部品はページ・ラベル・件ごとに何度も描かれるので、部品（path）ごとにまとめる。
 */
export interface ComponentRow {
  /** 最初に描かれた場所。一覧から選んだときに枠を示すのに使う。 */
  readonly item: OverlayItem;
  /** 描かれた回数（ページ・ラベル・件の数）。 */
  readonly instances: number;
  /** 入る文字数の目安。表は列ごとに並べる。 */
  readonly capacityLines: readonly string[];
  /** 描いた文字の中で、いちばん長いものの文字数。 */
  readonly longestText: string | undefined;
}

export function componentRowsOf(items: readonly OverlayItem[]): ComponentRow[] {
  const groups = new Map<string, OverlayItem[]>();
  for (const item of items) {
    // 表のセルは、表の行の「入る目安」に列ごとにまとめて出す。
    const kind = overlayKindOf(item.summary);
    if (isStructural(kind) || kind === 'cell') continue;
    const group = groups.get(item.path);
    if (group === undefined) groups.set(item.path, [item]);
    else group.push(item);
  }
  return [...groups.values()].flatMap((group): ComponentRow[] => {
    const [first] = group;
    if (first === undefined) return [];
    return [
      {
        item: first,
        instances: group.length,
        capacityLines: capacityLinesOf(first),
        longestText: longestTextOf(group),
      },
    ];
  });
}

function capacityLinesOf(item: OverlayItem): string[] {
  if (item.capacity !== undefined) {
    const shrink = item.shrinkCapacity;
    return shrink === undefined
      ? [formatCapacity(item.capacity)]
      : [formatCapacity(item.capacity), `縮小の下限で ${formatCapacity(shrink)}`];
  }
  return item.summary.columns.flatMap((column, index) => {
    const capacity = item.columnCapacities[index];
    return capacity === undefined
      ? []
      : [`${column.header || column.field}：${formatCapacity(capacity)}`];
  });
}

function longestTextOf(group: readonly OverlayItem[]): string | undefined {
  let longest: CharacterCount | undefined;
  for (const item of group) {
    if (item.text === undefined) continue;
    const count = countCharacters(item.text);
    if (longest === undefined || count.full + count.half > longest.full + longest.half)
      longest = count;
  }
  return longest === undefined ? undefined : formatCharacterCount(longest);
}
