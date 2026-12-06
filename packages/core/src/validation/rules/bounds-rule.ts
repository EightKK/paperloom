import type { Component } from '../../definition/components.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import { bodyAreaOf, extentInBox } from '../../definition/geometry.js';
import { createError, type Issue } from '../issue.js';
import type { ComponentVisit } from '../walk-components.js';
import type { DefinitionRule } from './definition-rule.js';
import { roundMm, TOLERANCE_MM } from './mm-tolerance.js';

/**
 * box の中に置いた部品が、box（body なら用紙の描ける領域）からはみ出していないかを確かめる。
 * box の幅が決まっていない場合（stack の中で幅を省略した box）は、幅の確認を行わない。
 */
export const boundsRule: DefinitionRule = (definition, visits) =>
  visits
    .filter((visit) => visit.placement === 'box' && visit.parent !== undefined)
    .flatMap((visit) => checkBounds(definition, visit));

function checkBounds(definition: FormDefinition, visit: ComponentVisit): Issue[] {
  const rowsPerPage =
    definition.pagination.mode === 'fixedRows' ? definition.pagination.rowsPerPage : 0;
  const extent = extentInBox(visit.component, rowsPerPage);
  const container = containerSizeOf(definition, visit.parent);
  if (extent === undefined || container === undefined) {
    return [];
  }
  const overflows: string[] = [];
  if (container.widthMm !== undefined && extent.rightMm > container.widthMm + TOLERANCE_MM) {
    overflows.push(
      `右端 ${roundMm(extent.rightMm)}mm が幅 ${roundMm(container.widthMm)}mm を超えています`,
    );
  }
  if (container.heightMm !== undefined && extent.bottomMm > container.heightMm + TOLERANCE_MM) {
    overflows.push(
      `下端 ${roundMm(extent.bottomMm)}mm が高さ ${roundMm(container.heightMm)}mm を超えています`,
    );
  }
  if (overflows.length === 0) {
    return [];
  }
  return [
    createError(
      'layout.out_of_bounds',
      visit.path,
      `box からはみ出しています。${overflows.join('。')}`,
    ),
  ];
}

interface ContainerSize {
  readonly widthMm: number | undefined;
  readonly heightMm: number | undefined;
}

function containerSizeOf(
  definition: FormDefinition,
  parent: Component | undefined,
): ContainerSize | undefined {
  if (parent === undefined || parent.type !== 'box') {
    return undefined;
  }
  if (parent === definition.body) {
    // body の box は、大きさを省略すると用紙の描ける領域（labelSheet ではラベル1枚）いっぱいになる。
    const area = bodyAreaOf(definition);
    return {
      widthMm: parent.widthMm ?? positiveOrUndefined(area.widthMm),
      heightMm: parent.heightMm ?? positiveOrUndefined(area.heightMm),
    };
  }
  return { widthMm: parent.widthMm, heightMm: parent.heightMm };
}

/** 描ける領域がない（余白が大きすぎる）ときは paper-rule.ts が知らせるので、その大きさとは比べない。 */
function positiveOrUndefined(valueMm: number): number | undefined {
  return valueMm > 0 ? valueMm : undefined;
}
