import { isContainerComponent, type Component } from '../definition/components.js';
import type { FormDefinition } from '../definition/form-definition.js';
import { appendPointer } from './issue.js';

/**
 * 部品が置かれている場所。置ける部品や必須の項目は、この値で決まる。
 * - page：single・fixedRows の帳票の body（用紙の内側いっぱいの領域）
 * - box：box の子。座標で配置する
 * - stack：stack の子、または flow の帳票の body。上から順に並ぶ
 * - row：row の子。左から順に並ぶ
 */
export type Placement = 'page' | 'box' | 'stack' | 'row';

export interface ComponentVisit {
  readonly component: Component;
  readonly path: string;
  readonly placement: Placement;
  /** 親の部品。body のときは undefined。 */
  readonly parent: Component | undefined;
}

export const BODY_PATH = '/body';

/** 帳票の body の置き場所。 */
export function bodyPlacement(definition: Pick<FormDefinition, 'pagination'>): Placement {
  return definition.pagination.mode === 'flow' ? 'stack' : 'page';
}

/** body から順に、すべての部品を親から子の順でたどる。 */
export function walkComponents(definition: FormDefinition): ComponentVisit[] {
  const visits: ComponentVisit[] = [];
  collect(definition.body, BODY_PATH, bodyPlacement(definition), undefined, visits);
  return visits;
}

function collect(
  component: Component,
  path: string,
  placement: Placement,
  parent: Component | undefined,
  visits: ComponentVisit[],
): void {
  visits.push({ component, path, placement, parent });
  if (!isContainerComponent(component)) {
    return;
  }
  const childPlacement: Placement = component.type;
  component.children.forEach((child, index) => {
    collect(child, appendPointer(path, 'children', index), childPlacement, component, visits);
  });
}
