import type { Component, PartComponent } from '../../definition/components.js';
import type { Condition } from '../../definition/condition.js';
import { appendPointer } from '../issue.js';

/**
 * 共通部品を使う場所（part）を含んだままの、部品の木。検証を通った帳票定義の型（Component）には part がないので、
 * 展開と共通部品の検証ではこの型で扱い、共通で見る項目だけに名前を付ける。
 */
export interface TreeNode {
  readonly type: string;
  readonly id?: string;
  readonly field?: string;
  readonly format?: unknown;
  readonly when?: Condition;
  readonly children?: readonly TreeNode[];
  readonly [key: string]: unknown;
}

/** 形の検証を通った部品を、part を含む木として扱う。 */
export function treeOf(component: Component): TreeNode {
  return component as unknown as TreeNode;
}

export function componentOf(node: TreeNode): Component {
  return node as unknown as Component;
}

/** 共通部品を使う場所なら、その部品として返す。 */
export function partUseOf(node: TreeNode): PartComponent | undefined {
  return node.type === 'part' ? (node as unknown as PartComponent) : undefined;
}

export interface NodeVisit {
  readonly node: TreeNode;
  readonly path: string;
}

/** すべての部品を、親から子の順でたどる。 */
export function walkTree(node: TreeNode, path: string): NodeVisit[] {
  const children = (node.children ?? []).flatMap((child, index) =>
    walkTree(child, `${path}/children/${index}`),
  );
  return [{ node, path }, ...children];
}

/** 部品の中の、値への参照（field、when の中の field、共通部品に渡す fields）。 */
export function fieldReferencesOf({
  node,
  path,
}: NodeVisit): { readonly reference: string; readonly path: string }[] {
  const own = node.field === undefined ? [] : [{ reference: node.field, path: `${path}/field` }];
  const when = node.when === undefined ? [] : conditionReferences(node.when, `${path}/when`);
  const passed = Object.entries(partUseOf(node)?.fields ?? {}).map(([name, reference]) => ({
    reference,
    path: appendPointer(path, 'fields', name),
  }));
  return [...own, ...when, ...passed];
}

function conditionReferences(
  condition: Condition,
  path: string,
): { readonly reference: string; readonly path: string }[] {
  const { field, all = [], any = [], not } = condition;
  return [
    ...(field === undefined ? [] : [{ reference: field, path: `${path}/field` }]),
    ...all.flatMap((item, index) => conditionReferences(item, `${path}/all/${index}`)),
    ...any.flatMap((item, index) => conditionReferences(item, `${path}/any/${index}`)),
    ...(not === undefined ? [] : conditionReferences(not, `${path}/not`)),
  ];
}
