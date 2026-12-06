import { hasDrawableArea } from '../../definition/geometry.js';
import { createError } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';

/**
 * 用紙から余白を除いた、描ける領域があることを確かめる。
 * 余白が用紙の幅か高さの半分以上あると、どの部品も置けない。flow の帳票では、内容が1ページに入らないまま
 * ページを作り続けることになる（Java の描画はメモリを使い果たしていた）。
 * 描ける領域がないときの部品・body・ラベルの並びのはみ出しは、同じ誤りの言い換えなので、
 * 各ルールは領域の大きさと比べない（bodyAreaOf を使う bounds-rule.ts・pagination-rule.ts・label-sheet-rule.ts）。
 */
export const paperRule: DefinitionRule = (definition) => {
  if (hasDrawableArea(definition)) {
    return [];
  }
  const { widthMm, heightMm, marginMm } = definition.paper;
  return [
    createError(
      'layout.out_of_bounds',
      '/paper/marginMm',
      `余白（marginMm）が用紙の幅か高さの半分以上あり、描ける領域がありません（用紙 ${widthMm}×${heightMm}mm、余白 ${marginMm}mm）。marginMm を小さくしてください`,
    ),
  ];
};
