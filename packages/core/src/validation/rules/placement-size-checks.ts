import type { Component, ComponentType } from '../../definition/components.js';
import type { Placement } from '../../definition/walk-components.js';
import { createError, createWarning, type Issue } from '../issue.js';

/**
 * 置き場所ごとに必須の、位置（xMm・yMm）と大きさ（widthMm・heightMm・weight）を確かめる。
 * 置き場所そのものが正しいか（placement-rule.ts）を確かめた後に使う。
 */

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

/** 縦書きの文字か。 */
export function isVertical(component: Component): boolean {
  return component.type === 'text' && component.writingMode === 'vertical';
}

/** 回す部品（rotateDeg が 0 以外）か。回した後の枠を決めるには幅と高さが要る。 */
function isRotated(component: Component): boolean {
  return 'rotateDeg' in component && component.rotateDeg !== undefined && component.rotateDeg !== 0;
}

/**
 * box の中では xMm・yMm が必要で、stack・row の中では使えない。
 *
 * @example checkPosition(text, 'box', '/body/children/0') // xMm がなければ layout.position_required
 */
export function checkPosition(component: Component, placement: Placement, path: string): Issue[] {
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

/**
 * 置き場所と部品の種類・書き方（縦書き・回転・桁枠）で必要になる大きさを確かめる。
 *
 * @example checkSize(image, 'stack', '/body/children/0') // heightMm がなければ layout.size_required
 */
export function checkSize(component: Component, placement: Placement, path: string): Issue[] {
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

/** weight は row の子でだけ使える（幅の比率なので、row の中でしか意味がない）。 */
export function checkWeight(component: Component, placement: Placement, path: string): Issue[] {
  if (placement === 'row' || !('weight' in component) || component.weight === undefined) {
    return [];
  }
  return [createError('layout.weight_outside_row', path, 'weight は row の子でだけ使えます')];
}

/**
 * 用紙いっぱいに描く body に書いた、使われない位置（xMm・yMm）と weight。誤りにすると、今まで使えていた帳票定義が
 * 使えなくなるので、警告で知らせる。大きさ（widthMm・heightMm）は、部品がはみ出さないかの検証に使うので知らせない。
 *
 * @example checkBodyPlacement(definition.body, '/body') // xMm があれば layout.position_not_allowed の警告
 */
export function checkBodyPlacement(body: Component, path: string): Issue[] {
  // box でない body は、pagination-rule.ts が layout.body_must_be_box で知らせる。
  if (body.type !== 'box') {
    return [];
  }
  const hasPosition = body.xMm !== undefined || body.yMm !== undefined;
  return [
    ...(hasPosition
      ? [
          createWarning(
            'layout.position_not_allowed',
            path,
            'body の xMm・yMm は使われません。本体は、描ける領域（用紙の余白の内側。labelSheet ではラベル1枚）いっぱいに描きます。位置を決めたい部品は、body の中の box に置いてください',
          ),
        ]
      : []),
    ...(body.weight !== undefined
      ? [
          createWarning(
            'layout.weight_outside_row',
            path,
            'body の weight は使われません。weight は row の子でだけ使えます',
          ),
        ]
      : []),
  ];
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
