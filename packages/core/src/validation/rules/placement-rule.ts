import type { Component, ComponentType } from '../../definition/components.js';
import { createError, type Issue } from '../issue.js';
import type { ComponentVisit, Placement } from '../../definition/walk-components.js';
import type { DefinitionRule } from './definition-rule.js';

/**
 * 部品を置ける場所と、置き場所ごとに必須の項目を確かめる。
 * body（page）に置けるのは box だけで、これは pagination-rule.ts で確かめる。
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

/** box の中に置くとき、xMm・yMm・widthMm・heightMm がすべて必要な部品。 */
const POSITIONED_TYPES: readonly ComponentType[] = [
  'box',
  'stack',
  'row',
  'text',
  'rect',
  'image',
  'barcode',
];

/** どこに置いても widthMm・heightMm が必要な部品。 */
const ALWAYS_SIZED_TYPES: readonly ComponentType[] = ['image', 'barcode'];

export const placementRule: DefinitionRule = (_definition, visits) =>
  visits.flatMap((visit) => checkPlacement(visit));

function checkPlacement(visit: ComponentVisit): Issue[] {
  const { component, placement, path } = visit;
  if (placement === 'page') {
    return [];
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

function isVertical(component: Component): boolean {
  return component.type === 'text' && component.writingMode === 'vertical';
}

/** 回す部品（rotateDeg が 0 以外）か。回した後の枠を決めるには幅と高さが要る。 */
function isRotated(component: Component): boolean {
  return 'rotateDeg' in component && component.rotateDeg !== undefined && component.rotateDeg !== 0;
}

function checkPosition(component: Component, placement: Placement, path: string): Issue[] {
  // line と fixedTable の座標はスキーマで必須。spacer などはそもそも座標を持たない。
  if (!POSITIONED_TYPES.includes(component.type)) {
    return [];
  }
  const xMm = 'xMm' in component ? component.xMm : undefined;
  const yMm = 'yMm' in component ? component.yMm : undefined;
  if (placement === 'box') {
    return xMm === undefined || yMm === undefined
      ? [createError('layout.position_required', path, 'box の中では xMm と yMm が必要です')]
      : [];
  }
  if (xMm === undefined && yMm === undefined) {
    return [];
  }
  return [
    createError(
      'layout.position_not_allowed',
      path,
      'xMm・yMm は box の中でだけ使えます。stack・row の中では並び順で位置が決まります',
    ),
  ];
}

function checkSize(component: Component, placement: Placement, path: string): Issue[] {
  const missing = missingSizeNames(component, placement);
  if (missing.length === 0) {
    return [];
  }
  return [
    createError(
      'layout.size_required',
      path,
      `${component.type} には ${missing.join('・')} が必要です${sizeReasonOf(component)}`,
    ),
  ];
}

function missingSizeNames(component: Component, placement: Placement): string[] {
  const { widthMm, heightMm, weight } = sizeOf(component);
  if (
    needsWidthAndHeight(component.type, placement) ||
    isVertical(component) ||
    isRotated(component)
  ) {
    const missing: string[] = [];
    if (widthMm === undefined) missing.push('widthMm');
    if (heightMm === undefined) missing.push('heightMm');
    return missing;
  }
  // 桁枠は widthMm を枠の数で等分するので、どこに置いても幅が要る。
  if (component.type === 'text' && component.cells !== undefined && widthMm === undefined) {
    return ['widthMm（cells を使うとき）'];
  }
  // box の子は座標で置くので、流し込みの中でも高さが決まっていないと描けない。
  if (component.type === 'box' && heightMm === undefined) {
    return ['heightMm'];
  }
  if (component.type === 'spacer' && placement === 'stack' && heightMm === undefined) {
    return ['heightMm'];
  }
  if (component.type === 'spacer' && placement === 'row' && widthMm === undefined && !weight) {
    return ['widthMm か weight'];
  }
  return [];
}

/** 縦書きや回転のために大きさが要るとき、その理由を添える。 */
function sizeReasonOf(component: Component): string {
  if (isVertical(component))
    return '（縦書きの文字は、枠の大きさが決まっていないと行を並べられません）';
  if (isRotated(component)) return '（回す部品は、回した後の枠の大きさを指定します）';
  return '';
}

function needsWidthAndHeight(type: ComponentType, placement: Placement): boolean {
  return (
    (placement === 'box' && POSITIONED_TYPES.includes(type)) || ALWAYS_SIZED_TYPES.includes(type)
  );
}

interface ComponentSize {
  readonly widthMm: number | undefined;
  readonly heightMm: number | undefined;
  readonly weight: number | undefined;
}

function sizeOf(component: Component): ComponentSize {
  return {
    widthMm: 'widthMm' in component ? component.widthMm : undefined,
    heightMm: 'heightMm' in component ? component.heightMm : undefined,
    weight: 'weight' in component ? component.weight : undefined,
  };
}

function checkWeight(component: Component, placement: Placement, path: string): Issue[] {
  if (placement === 'row' || !('weight' in component) || component.weight === undefined) {
    return [];
  }
  return [createError('layout.weight_outside_row', path, 'weight は row の子でだけ使えます')];
}
