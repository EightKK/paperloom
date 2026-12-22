import type { Component, ComponentType } from '../../definition/components.js';
import { createError, type Issue } from '../issue.js';
import type { ComponentVisit, Placement } from '../../definition/walk-components.js';
import type { DefinitionRule } from './definition-rule.js';
import {
  checkBodyPlacement,
  checkPosition,
  checkSize,
  checkWeight,
  isVertical,
} from './placement-size-checks.js';

/**
 * 部品を置ける場所と、置き場所ごとに必須の項目を確かめる。
 * body（page）に置けるのは box だけで、これは pagination-rule.ts で確かめる。
 * 置き場所ごとに必須の位置と大きさは placement-size-checks.ts で確かめる。
 */

const ALLOWED_PLACEMENTS: Readonly<Record<ComponentType, readonly Placement[]>> = {
  box: ['page', 'box', 'stack', 'row'],
  stack: ['box', 'stack', 'row'],
  row: ['box', 'stack', 'row'],
  text: ['box', 'stack', 'row'],
  line: ['box'],
  rect: ['box'],
  rule: ['stack'],
  spacer: ['stack', 'row'],
  image: ['box', 'stack', 'row'],
  barcode: ['box', 'stack', 'row'],
  table: ['stack'],
  fixedTable: ['box'],
};

const PLACEMENT_NAMES: Readonly<Record<Placement, string>> = {
  page: '帳票の本体（body）',
  box: 'box の中',
  stack: 'stack の中（flow の帳票の body を含む）',
  row: 'row の中',
};

export const placementRule: DefinitionRule = (_definition, visits) =>
  visits.flatMap((visit) => checkPlacement(visit));

function checkPlacement(visit: ComponentVisit): Issue[] {
  const { component, placement, path } = visit;
  if (placement === 'page') {
    return checkBodyPlacement(component, path);
  }
  if (!ALLOWED_PLACEMENTS[component.type].includes(placement)) {
    const allowed = ALLOWED_PLACEMENTS[component.type]
      .filter((name) => name !== 'page')
      .map((name) => PLACEMENT_NAMES[name])
      .join('、');
    return [
      createError(
        'layout.not_allowed_here',
        path,
        `${component.type} は${PLACEMENT_NAMES[placement]}に置けません。置ける場所：${allowed}`,
      ),
    ];
  }
  return [
    ...checkPosition(component, placement, path),
    ...checkSize(component, placement, path),
    ...checkWeight(component, placement, path),
    ...checkVerticalCells(component, path),
    ...checkModuleWidth(component, path),
  ];
}

/** カスタマバーコードはバーと間隔の比が規格で決まっているので、moduleMm で描けない。 */
function checkModuleWidth(component: Component, path: string): Issue[] {
  if (
    component.type !== 'barcode' ||
    component.symbology !== 'japanpost' ||
    component.moduleMm === undefined
  ) {
    return [];
  }
  return [
    createError(
      'layout.module_not_supported',
      `${path}/moduleMm`,
      'moduleMm は japanpost（カスタマバーコード）には使えません。バーと間隔の比が規格で決まっているため、枠の大きさで決めます',
    ),
  ];
}

/** 縦書きの文字は、1文字ずつの枠（cells）に入れられない。 */
function checkVerticalCells(component: Component, path: string): Issue[] {
  if (component.type !== 'text' || !isVertical(component) || component.cells === undefined) {
    return [];
  }
  return [
    createError(
      'layout.vertical_text_cells',
      `${path}/cells`,
      'cells は横書きの文字でだけ使えます。縦書き（writingMode: vertical）では使えません',
    ),
  ];
}
