import type { FormDefinition } from '@paperloom/core';
import { definitionNodesOf, withDescendants, type DefinitionNode } from './definition-nodes.js';

/** 変更前と変更後で、同じ部品とみなしたもの。 */
export interface NodePair {
  readonly before: DefinitionNode;
  readonly after: DefinitionNode;
  /** 別の枠（box など）の中へ移ったか。 */
  readonly hasNewParent: boolean;
}

export interface NodeMatch {
  readonly pairs: readonly NodePair[];
  /** 変更前だけ・変更後だけにある部品。消した・足した枠の中の部品も含む。 */
  readonly removed: readonly DefinitionNode[];
  readonly added: readonly DefinitionNode[];
}

/** 変更前と変更後の帳票定義の、すべての部品の場所。 */
export function pathsOf({ pairs, removed, added }: NodeMatch): {
  readonly before: ReadonlySet<string>;
  readonly after: ReadonlySet<string>;
} {
  return {
    before: new Set([
      ...pairs.map(({ before }) => before.path),
      ...removed.map(({ path }) => path),
    ]),
    after: new Set([...pairs.map(({ after }) => after.path), ...added.map(({ path }) => path)]),
  };
}

/** これより似ていない部品は、書き換えたものではなく、消して足したものとみなす。 */
const MIN_SIMILARITY = 0.5;

/**
 * 変更前と変更後の部品を対応付ける。
 *
 * id のある部品は、id だけで対応付ける。id が変わった部品は、中身が同じでも、消して足したものとして扱う
 * （名前を変えて、保護した部品の検査を外せないようにするため）。id のない部品は、同じ枠の中の並び順と中身の近さで
 * 対応付ける。場所（JSON Pointer）では、前に部品を足しただけで、後ろのすべてが別の部品になるため。
 */
export function matchDefinitions(before: FormDefinition, after: FormDefinition): NodeMatch {
  const [beforeRoots, afterRoots] = [definitionNodesOf(before), definitionNodesOf(after)];
  const [beforeAll, afterAll] = [beforeRoots, afterRoots].map((roots) =>
    roots.flatMap(withDescendants),
  ) as [DefinitionNode[], DefinitionNode[]];
  const partners = pairById(beforeAll, afterAll);
  const oldIds = new Set(beforeAll.map(({ id }) => id));

  const matchSiblings = (olds: readonly DefinitionNode[], news: readonly DefinitionNode[]) => {
    const freeOlds = olds.filter((node) => node.id === undefined && !partners.has(node));
    const taken = new Set(partners.values());
    const freeNews = news.filter(
      (node) => !taken.has(node) && (node.id === undefined || !oldIds.has(node.id)),
    );
    for (const [old, fresh] of align(freeOlds, freeNews)) partners.set(old, fresh);
  };
  matchSiblings(beforeRoots, afterRoots);
  // 親を先に対応付けてあるので、子は、対応する親の子どうしで比べられる。
  for (const old of beforeAll) {
    const partner = partners.get(old);
    if (partner !== undefined) matchSiblings(old.children, partner.children);
  }
  return summarize(beforeAll, afterAll, partners);
}

function pairById(olds: readonly DefinitionNode[], news: readonly DefinitionNode[]) {
  const byId = new Map(news.flatMap((node) => (node.id === undefined ? [] : [[node.id, node]])));
  const partners = new Map<DefinitionNode, DefinitionNode>();
  for (const old of olds) {
    const partner = old.id === undefined ? undefined : byId.get(old.id);
    if (partner !== undefined) partners.set(old, partner);
  }
  return partners;
}

function summarize(
  beforeAll: readonly DefinitionNode[],
  afterAll: readonly DefinitionNode[],
  partners: ReadonlyMap<DefinitionNode, DefinitionNode>,
): NodeMatch {
  const [oldParents, newParents] = [parentsOf(beforeAll), parentsOf(afterAll)];
  const pairs = [...partners].map(([before, after]) => {
    const parent = oldParents.get(before);
    const expected = parent === undefined ? undefined : partners.get(parent);
    return { before, after, hasNewParent: expected !== newParents.get(after) };
  });
  const taken = new Set(partners.values());
  return {
    pairs,
    removed: beforeAll.filter((node) => !partners.has(node)),
    added: afterAll.filter((node) => !taken.has(node)),
  };
}

function parentsOf(nodes: readonly DefinitionNode[]): Map<DefinitionNode, DefinitionNode> {
  return new Map(
    nodes.flatMap((parent) => parent.children.map((child) => [child, parent] as const)),
  );
}

/** 並び順を保ったまま、近さの合計がいちばん大きくなる組み合わせを選ぶ。 */
function align(
  olds: readonly DefinitionNode[],
  news: readonly DefinitionNode[],
): (readonly [DefinitionNode, DefinitionNode])[] {
  const width = news.length + 1;
  const scores = new Float64Array((olds.length + 1) * width);
  const similarities = olds.map((old) => news.map((fresh) => similarityOf(old, fresh)));
  const scoreAt = (row: number, column: number) => scores[row * width + column] ?? 0;
  for (let row = olds.length - 1; row >= 0; row -= 1) {
    for (let column = news.length - 1; column >= 0; column -= 1) {
      const similarity = similarities[row]?.[column] ?? 0;
      const paired = similarity === 0 ? 0 : similarity + scoreAt(row + 1, column + 1);
      const skipped = Math.max(scoreAt(row + 1, column), scoreAt(row, column + 1));
      scores[row * width + column] = Math.max(paired, skipped);
    }
  }
  const pairs: (readonly [DefinitionNode, DefinitionNode])[] = [];
  let [row, column] = [0, 0];
  while (row < olds.length && column < news.length) {
    const [old, fresh] = [olds[row], news[column]];
    const similarity = similarities[row]?.[column] ?? 0;
    const isPaired =
      similarity > 0 && scoreAt(row, column) === similarity + scoreAt(row + 1, column + 1);
    if (isPaired && old !== undefined && fresh !== undefined) {
      pairs.push([old, fresh]);
      row += 1;
      column += 1;
    } else if (scoreAt(row + 1, column) >= scoreAt(row, column + 1)) row += 1;
    else column += 1;
  }
  return pairs;
}

/** 中身の近さ（0〜1）。同じ項目の割合。種類が違うか、近くなければ 0。 */
function similarityOf(a: DefinitionNode, b: DefinitionNode): number {
  if (a.kind !== b.kind) return 0;
  const names = new Set([...a.own.keys(), ...b.own.keys()]);
  const same = [...names].filter((name) => a.own.get(name) === b.own.get(name)).length;
  const signatures = new Set(b.children.map(signatureOf));
  const sameChildren = a.children.filter((child) => signatures.has(signatureOf(child))).length;
  const childCount = Math.max(a.children.length, b.children.length);
  // 種類が同じことも1つと数える。項目のない枠（stack など）を、似ていないとみなさないため。
  const similarity = (1 + same + sameChildren) / (1 + names.size + childCount);
  return similarity >= MIN_SIMILARITY ? similarity : 0;
}

function signatureOf({ kind, own }: DefinitionNode): string {
  return `${kind} ${stableEntries(own)}`;
}

function stableEntries(own: ReadonlyMap<string, string>): string {
  return [...own]
    .map(([name, value]) => `${name}=${value}`)
    .sort()
    .join('\n');
}
