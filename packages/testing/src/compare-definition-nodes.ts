import type { FormDefinition } from '@paperloom/core';
import type { RawFinding } from './compare-changes.js';
import type { ChangeAttribute } from './change-plan.js';
import { stableJson, type DefinitionNode } from './definition-nodes.js';
import type { NodeMatch, NodePair } from './match-nodes.js';

/**
 * 部品の項目が、どの属性にあたるか。ここにない項目は style とする。描画の記録に出ない項目（色・線など）の変更も、
 * 必ずどれかの属性の違いとして知らせるため。
 */
const ATTRIBUTE_OF: Readonly<Record<string, ChangeAttribute>> = {
  ...attributes('text', [
    'text',
    'header',
    'format',
    'prefix',
    'suffix',
    'padStart',
    'emptyText',
    'alt',
  ]),
  // 列のバーコード・画像・下段は、参照元と見た目の指定を1つの項目に持つ。影響の大きい参照元として扱う。
  ...attributes('source', ['field', 'source', 'src', 'barcode', 'image', 'lower']),
  ...attributes('position', ['xMm', 'yMm', 'toXMm', 'toYMm', 'rotateDeg']),
  ...attributes('size', [
    ...['widthMm', 'heightMm', 'weight', 'gapMm', 'rowHeightMm', 'headerHeightMm', 'moduleMm'],
    ...['cellPaddingMm', 'lineHeight'],
  ]),
  ...attributes('font', ['font', 'fontPt', 'minFontPt', 'headerFontPt', 'textFontPt', 'bold']),
  ...attributes('visibility', ['when', 'hideRepeated', 'print']),
};

function attributes(attribute: ChangeAttribute, names: readonly string[]) {
  return Object.fromEntries(names.map((name) => [name, attribute]));
}

/** 描画に関わらないか、部品として別に比べる、帳票定義の直下の項目。 */
const SKIPPED_SETTINGS = new Set([
  ...['$schema', 'formatVersion', 'id', 'version', 'title', 'description', 'extends'],
  ...['body', 'background', 'watermark'],
]);

/** 帳票定義どうしの違い。描画の記録に出ない違い（色・線・保護した部品の改名など）も見つける。 */
export function compareDefinitionNodes(
  before: FormDefinition,
  after: FormDefinition,
  match: NodeMatch,
): RawFinding[] {
  return [
    ...compareSettings(before, after),
    ...match.removed.map((node) => presence('remove', node)),
    ...match.added.map((node) => presence('add', node)),
    ...match.pairs.flatMap(comparePair),
  ];
}

function presence(operation: 'add' | 'remove', node: DefinitionNode): RawFinding {
  return { operation, source: 'definition', id: node.id, path: node.path, node };
}

function compareSettings(before: FormDefinition, after: FormDefinition): RawFinding[] {
  const [olds, news] = [new Map(Object.entries(before)), new Map(Object.entries(after))];
  return [...new Set([...olds.keys(), ...news.keys()])]
    .filter((name) => !SKIPPED_SETTINGS.has(name))
    .filter((name) => stableJson(olds.get(name)) !== stableJson(news.get(name)))
    .map((name) => ({
      operation: 'change',
      source: 'definition',
      path: `/${name}`,
      attribute: 'definition',
      before: olds.get(name),
      after: news.get(name),
      node: undefined,
    }));
}

function comparePair({ before, after, hasNewParent }: NodePair): RawFinding[] {
  const change = (attribute: ChangeAttribute, old: unknown, fresh: unknown): RawFinding => ({
    operation: 'change',
    source: 'definition',
    id: before.id,
    path: before.path,
    attribute,
    before: old,
    after: fresh,
    node: before,
  });
  const names = [...new Set([...before.own.keys(), ...after.own.keys()])];
  return [
    ...(before.kind === after.kind ? [] : [change('style', before.kind, after.kind)]),
    ...(hasNewParent ? [change('position', before.path, after.path)] : []),
    ...names
      .filter((name) => before.own.get(name) !== after.own.get(name))
      .map((name) =>
        change(
          ATTRIBUTE_OF[name] ?? 'style',
          { [name]: valueOf(before, name) },
          { [name]: valueOf(after, name) },
        ),
      ),
  ];
}

function valueOf(node: DefinitionNode, name: string): unknown {
  const text = node.own.get(name);
  return text === undefined ? null : (JSON.parse(text) as unknown);
}
