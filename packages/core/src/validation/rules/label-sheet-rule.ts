import {
  contentAreaOf,
  hasDrawableArea,
  labelGridExtentOf,
  labelPitchOf,
} from '../../definition/geometry.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import { createError, type Issue } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';
import { LABEL_GRID_TOLERANCE_MM, roundMm } from './mm-tolerance.js';

const PAGINATION_PATH = '/pagination';

/**
 * ラベル用紙（labelSheet）の面の並びを確かめる。
 * - 隣り合うラベルが重ならないこと（pitch がラベルの大きさ以上）
 * - すべての面が用紙の描ける領域に収まること
 */
export const labelSheetRule: DefinitionRule = (definition) => [
  ...checkOverlap(definition),
  ...checkGridInsidePaper(definition),
];

function checkOverlap(definition: FormDefinition): Issue[] {
  const { pagination } = definition;
  if (pagination.mode !== 'labelSheet') {
    return [];
  }
  const pitch = labelPitchOf(pagination);
  const overlapsX =
    pagination.columns > 1 && pitch.xMm + LABEL_GRID_TOLERANCE_MM < pagination.labelWidthMm;
  const overlapsY =
    pagination.rows > 1 && pitch.yMm + LABEL_GRID_TOLERANCE_MM < pagination.labelHeightMm;
  if (!overlapsX && !overlapsY) {
    return [];
  }
  return [
    createError(
      'layout.labels_overlap',
      PAGINATION_PATH,
      `隣り合うラベルが重なります。pitchXMm・pitchYMm をラベルの大きさ（${pagination.labelWidthMm}×${pagination.labelHeightMm}mm）以上にしてください`,
    ),
  ];
}

function checkGridInsidePaper(definition: FormDefinition): Issue[] {
  const { pagination } = definition;
  // 描ける領域がないときは、paper-rule.ts が余白の誤りとして知らせる。
  if (pagination.mode !== 'labelSheet' || !hasDrawableArea(definition)) {
    return [];
  }
  const area = contentAreaOf(definition);
  const extent = labelGridExtentOf(pagination);
  if (
    extent.rightMm <= area.widthMm + LABEL_GRID_TOLERANCE_MM &&
    extent.bottomMm <= area.heightMm + LABEL_GRID_TOLERANCE_MM
  ) {
    return [];
  }
  return [
    createError(
      'layout.out_of_bounds',
      PAGINATION_PATH,
      `ラベルの並びが用紙の描ける領域（${roundMm(area.widthMm)}×${roundMm(area.heightMm)}mm）からはみ出します（右端 ${roundMm(extent.rightMm)}mm・下端 ${roundMm(extent.bottomMm)}mm）`,
    ),
  ];
}
