import {
  isContainerComponent,
  mergedCellsOf,
  type Component,
  type FormDefinition,
} from '@paperloom/core';

/** flow の帳票のページ番号の場所。 */
export const PAGE_NUMBER_PATH = '/pagination/pageNumber';

/**
 * 帳票定義の中の、描画の記録に現れうる場所。期待値が指す部品が本当にあるかを、記録ではなく定義で確かめるために使う
 * （記録だけで確かめると、書き間違えた場所と、描かなかった部品を区別できない）。
 */
export interface DefinitionParts {
  /** 描画の記録の path に現れうる場所。 */
  readonly paths: ReadonlySet<string>;
  /** 部品の id から場所。 */
  readonly pathById: ReadonlyMap<string, string>;
}

export function definitionPartsOf(definition: FormDefinition): DefinitionParts {
  const components = componentsUnder(definition.body, '/body');
  const paths = new Set(
    components.flatMap(({ component, path }) => [path, ...tablePartsOf(component, path)]),
  );
  if (definition.background !== undefined) paths.add('/background');
  if (definition.watermark !== undefined) paths.add('/watermark');
  if (definition.pagination.mode === 'flow' && definition.pagination.pageNumber !== undefined) {
    paths.add(PAGE_NUMBER_PATH);
  }
  const named = components.flatMap(({ component: { id }, path }) =>
    id === undefined ? [] : [{ id, path }],
  );
  return {
    paths,
    pathById: new Map(named.map(({ id, path }) => [id, path])),
  };
}

function componentsUnder(
  component: Component,
  path: string,
): { component: Component; path: string }[] {
  const children = isContainerComponent(component) ? component.children : [];
  return [
    { component, path },
    ...children.flatMap((child, index) => componentsUnder(child, `${path}/children/${index}`)),
  ];
}

/** 表の見出し・列・下段・まとめの見出し・横に結合したセル・グループの見出し・空の表の文言の場所。 */
function tablePartsOf(component: Component, path: string): string[] {
  if (component.type !== 'table' && component.type !== 'fixedTable') return [];
  const columns = component.columns.flatMap((column, index) => {
    const own = `${path}/columns/${index}`;
    const lower = column.lower === undefined ? [] : [`${own}/lower`, `${own}/lower/header`];
    return [own, `${own}/header`, ...lower];
  });
  const headerGroups = (component.headerGroups ?? []).flatMap((tier, tierIndex) =>
    tier.map((_, index) => `${path}/headerGroups/${tierIndex}/${index}/header`),
  );
  const merged = mergedCellsOf(component).map(({ pointer }) => `${path}${pointer}`);
  if (component.type !== 'table') return [...columns, ...headerGroups, ...merged];
  const group = component.group === undefined ? [] : [`${path}/group/header`];
  return [...columns, ...headerGroups, ...merged, ...group, `${path}/emptyText`];
}
