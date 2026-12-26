import { isContainerComponent, type Component, type FormDefinition } from '@paperloom/core';

/**
 * 帳票定義を、変更前と変更後で対応付ける単位に分けたもの。部品のほかに、表の列・下地・透かし・ページ番号も1つと数える。
 */
export interface DefinitionNode {
  /** 帳票定義の中の場所（JSON Pointer）。 */
  readonly path: string;
  readonly id: string | undefined;
  /** 部品の type。部品でないものは column・background・watermark・pageNumber。 */
  readonly kind: string;
  /** 子（children・columns）と、描画に関わらない項目を除いた中身。 */
  readonly own: ReadonlyMap<string, string>;
  readonly children: readonly DefinitionNode[];
}

/** 描画に関わらない項目。id は、対応付けに使うので中身とは比べない。 */
const IGNORED_NAMES = new Set(['id', 'type', 'description', 'children', 'columns']);

/**
 * 帳票定義の直下の部品（body・下地・透かし・ページ番号）。
 *
 * @example definitionNodesOf(definition).map(({ path }) => path) // ['/body', '/watermark']
 */
export function definitionNodesOf(definition: FormDefinition): readonly DefinitionNode[] {
  const { background, watermark, pagination } = definition;
  const hasPageNumber = pagination.mode === 'flow' && pagination.pageNumber !== undefined;
  return [
    componentNode(definition.body, '/body'),
    ...(background === undefined ? [] : [leaf('/background', 'background', background)]),
    ...(watermark === undefined ? [] : [leaf('/watermark', 'watermark', watermark)]),
    // ページ番号の指定は pagination の中にあり、その違いは /pagination の違いとして知らせる。
    ...(hasPageNumber ? [leaf('/pagination/pageNumber', 'pageNumber', {})] : []),
  ];
}

/** 部品とその子孫。親を先に並べる。 */
export function withDescendants(node: DefinitionNode): readonly DefinitionNode[] {
  return [node, ...node.children.flatMap(withDescendants)];
}

function componentNode(component: Component, path: string): DefinitionNode {
  return {
    path,
    id: component.id,
    kind: component.type,
    own: ownOf(component),
    children: childrenOf(component, path),
  };
}

function childrenOf(component: Component, path: string): DefinitionNode[] {
  if (isContainerComponent(component)) {
    return component.children.map((child, index) =>
      componentNode(child, `${path}/children/${index}`),
    );
  }
  if (component.type !== 'table' && component.type !== 'fixedTable') return [];
  return component.columns.map((column, index) =>
    leaf(`${path}/columns/${index}`, 'column', column),
  );
}

function leaf(path: string, kind: string, input: object): DefinitionNode {
  return { path, id: undefined, kind, own: ownOf(input), children: [] };
}

/** 項目ごとの値を、比べられる文字列にする。 */
function ownOf(input: object): ReadonlyMap<string, string> {
  return new Map(
    Object.entries(input)
      .filter(([name, value]) => !IGNORED_NAMES.has(name) && value !== undefined)
      .map(([name, value]) => [name, stableJson(value)]),
  );
}

/** 項目の並び順によらない JSON。並べ替えただけの定義を、違いとして数えないため。 */
export function stableJson(value: unknown): string {
  return JSON.stringify(value, (_key, item: unknown) =>
    typeof item === 'object' && item !== null && !Array.isArray(item)
      ? Object.fromEntries(Object.entries(item).sort(([a], [b]) => (a < b ? -1 : 1)))
      : item,
  );
}

/** 記録の場所から、表の列の見出し・下段・グループの見出し・空の表の文言を除き、部品か列の場所にする。 */
export function nodePathOf(path: string): string {
  return path.replace(
    /(?<=\/columns\/\d+)(?:\/lower)?(?:\/header)?$|\/group\/header$|\/emptyText$/,
    '',
  );
}
