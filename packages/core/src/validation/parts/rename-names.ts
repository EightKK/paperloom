import type { Condition } from '../../definition/condition.js';
import { parseFieldReference } from '../../values/field-reference.js';
import { ownValue } from '../../values/own-value.js';
import type { TreeNode } from './part-tree.js';

/** 共通部品の中の名前を、使う側の名前に読み替えるための情報。 */
export interface NameMapping {
  /** 使う場所の id。共通部品の中の名前の前に付ける。 */
  readonly namespace: string;
  /** 共通部品の項目名と、渡す値（使う側の項目名か $text.名前）。 */
  readonly fields: Readonly<Record<string, string>>;
}

/**
 * 共通部品の中の名前を、使う側の帳票での名前にする。同じ共通部品を2か所で使っても、別の帳票の名前と重ならないようにする。
 *
 * @example namespaced('shipTo', 'postal') // 'shipTo_postal'
 */
export function namespaced(namespace: string, name: string): string {
  return `${namespace}_${name}`;
}

/** 部品と、その子の中の名前（id・書式・文言・項目）を読み替える。中の共通部品は、先に展開しておく。 */
export function renameNames(node: TreeNode, mapping: NameMapping): TreeNode {
  const { namespace } = mapping;
  return {
    ...node,
    ...(node.id === undefined ? {} : { id: namespaced(namespace, node.id) }),
    ...(node.field === undefined ? {} : { field: renameReference(node.field, mapping) }),
    ...(typeof node.format === 'string' ? { format: namespaced(namespace, node.format) } : {}),
    ...(node.when === undefined ? {} : { when: renameCondition(node.when, mapping) }),
    ...(node.children === undefined
      ? {}
      : { children: node.children.map((child) => renameNames(child, mapping)) }),
  };
}

function renameCondition(condition: Condition, mapping: NameMapping): Condition {
  const { field, all, any, not } = condition;
  return {
    ...condition,
    ...(field === undefined ? {} : { field: renameReference(field, mapping) }),
    ...(all === undefined ? {} : { all: all.map((item) => renameCondition(item, mapping)) }),
    ...(any === undefined ? {} : { any: any.map((item) => renameCondition(item, mapping)) }),
    ...(not === undefined ? {} : { not: renameCondition(not, mapping) }),
  };
}

/** $page・$record・$copy は、使う帳票の値をそのまま参照する。 */
function renameReference(reference: string, { namespace, fields }: NameMapping): string {
  const parsed = parseFieldReference(reference);
  if (parsed?.kind === 'value') return ownValue(fields, parsed.key) ?? reference;
  if (parsed?.kind === 'text') return `$text.${namespaced(namespace, parsed.name)}`;
  return reference;
}
