import type { Component, TableComponent } from '../../definition/components.js';
import type { FormDefinition } from '../../definition/form-definition.js';
import type { ComponentVisit } from '../../definition/walk-components.js';
import { createError, type Issue } from '../issue.js';
import type { DefinitionRule } from './definition-rule.js';

/**
 * 表の改ページの指定（group の keepTogether・pageBreak と、rowBreaks）が、効く場所に書いてあるかを確かめる。
 * 途中で改ページできるのは、flow の帳票の body から、高さを決めない stack だけをたどった先の表だけ。ほかの場所では
 * 黙って効かないので、エラーで知らせる。グループの見出しだけなら、どこに置いた表でも使える。
 */
export const tableBreakRule: DefinitionRule = (definition, visits) => {
  const flowing = new Set<Component>();
  return visits.flatMap((visit) => {
    if (isFlowing(definition, visit, flowing)) flowing.add(visit.component);
    const { component, path } = visit;
    return component.type !== 'table' || flowing.has(component)
      ? []
      : breakSettingsOf(component).map((name) => unavailable(`${path}/${name}`));
  });
};

/** 途中で改ページできる stack と、その中の表か。親から順にたどるので、親の判定は済んでいる。 */
function isFlowing(
  definition: FormDefinition,
  { component, parent }: ComponentVisit,
  flowing: ReadonlySet<Component>,
): boolean {
  if (definition.pagination.mode !== 'flow') return false;
  // body の stack は、heightMm があっても中を流し込む。
  if (parent === undefined) return component.type === 'stack';
  if (!flowing.has(parent)) return false;
  return (
    component.type === 'table' || (component.type === 'stack' && component.heightMm === undefined)
  );
}

function breakSettingsOf({ group, rowBreaks }: TableComponent): string[] {
  return [
    ...(group?.keepTogether === true ? ['group/keepTogether'] : []),
    ...(group?.pageBreak === true ? ['group/pageBreak'] : []),
    ...(rowBreaks === undefined ? [] : ['rowBreaks']),
  ];
}

function unavailable(path: string): Issue {
  return createError(
    'layout.page_break_not_available',
    path,
    '改ページの指定は、flow の帳票の body か、その中の高さを決めない stack に直接置いた表でだけ使えます',
  );
}
