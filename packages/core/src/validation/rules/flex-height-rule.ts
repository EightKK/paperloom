import type { Component, RowComponent, StackComponent } from '../../definition/components.js';
import { DEFAULTS } from '../../definition/defaults.js';
import type { ComponentVisit } from '../../definition/walk-components.js';
import { createError, type Issue } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';
import { roundMm, TOLERANCE_MM } from './mm-tolerance.js';

/**
 * heightMm を書いた stack・row の子が、その高さからはみ出していないかを確かめる。
 * ブラウザも Java も、stack・row の子を縮めずに描く（stack は上から続けて置き、row は子の heightMm を保つ）ので、
 * 子は stack・row の外にはみ出し、後ろの部品に重なるか、用紙の下で切れる。box の子のはみ出し（bounds-rule.ts）と
 * 同じ誤りとして layout.out_of_bounds で知らせる。
 *
 * - stack：子の高さと間（gapMm）の合計を比べる。子の高さがすべて帳票定義で決まるときだけ比べ、印字データで高さが
 *   変わる子（heightMm のない文字や表）があれば、描画時の確認に任せる。表示の条件（when）のある子は、描かないことが
 *   あり、描かなければ場所も詰めるので数えない（どれか1つを出す子を並べた stack を誤りにしないため）
 * - row：子を1つずつ row の高さと比べる。when のある子も、描いたときにははみ出すので比べる
 */
export const flexHeightRule: DefinitionRule = (_definition, visits) =>
  visits.flatMap((visit) => checkFlexHeight(visit));

function checkFlexHeight(visit: ComponentVisit): Issue[] {
  const { component, path } = visit;
  if (component.type === 'stack' && component.heightMm !== undefined) {
    return checkStack(component, component.heightMm, path);
  }
  if (component.type === 'row' && component.heightMm !== undefined) {
    return checkRow(component, component.heightMm, path);
  }
  return [];
}

function checkStack(stack: StackComponent, heightMm: number, path: string): Issue[] {
  const shown = stack.children.filter((child) => child.when === undefined);
  let totalMm = 0;
  for (const child of shown) {
    const childHeightMm = knownHeightMm(child);
    if (childHeightMm === undefined) {
      return [];
    }
    totalMm += childHeightMm;
  }
  totalMm += (stack.gapMm ?? DEFAULTS.gapMm) * Math.max(shown.length - 1, 0);
  if (totalMm <= heightMm + TOLERANCE_MM) {
    return [];
  }
  return [
    createError(
      'layout.out_of_bounds',
      path,
      `stack からはみ出しています。子の高さと間（gapMm）の合計 ${roundMm(totalMm)}mm が stack の高さ ${roundMm(heightMm)}mm を超えています`,
    ),
  ];
}

function checkRow(row: RowComponent, heightMm: number, path: string): Issue[] {
  const taller = row.children.flatMap((child, index) => {
    const childHeightMm = knownHeightMm(child);
    return childHeightMm !== undefined && childHeightMm > heightMm + TOLERANCE_MM
      ? [`children/${index} は ${roundMm(childHeightMm)}mm`]
      : [];
  });
  if (taller.length === 0) {
    return [];
  }
  return [
    createError(
      'layout.out_of_bounds',
      path,
      `row からはみ出しています。子の高さが row の高さ ${roundMm(heightMm)}mm を超えています（${taller.join('・')}）`,
    ),
  ];
}

/**
 * 帳票定義だけで決まる部品の高さ（mm）。heightMm を書いた部品はその値、rule は線の太さ（ブラウザも Java も、
 * 線の太さを高さにする）。ほかは印字データや描いた結果で変わるので undefined。
 */
function knownHeightMm(component: Component): number | undefined {
  if (component.type === 'rule') {
    return component.thicknessMm ?? DEFAULTS.lineMm;
  }
  return 'heightMm' in component ? component.heightMm : undefined;
}
