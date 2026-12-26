import type { FormDefinition, RenderTrace } from '@paperloom/core';
import type { ChangeFinding, PageRegion } from './change-finding.js';
import {
  DEFAULT_POSITION_TOLERANCE_MM,
  isSettingPath,
  type ChangeAllowance,
  type ChangePlan,
  type ChangeTarget,
} from './change-plan.js';
import { compareDefinitionNodes } from './compare-definition-nodes.js';
import { compareRenderTraces } from './compare-render-traces.js';
import { ownerPathOf, withDescendants, type DefinitionNode } from './definition-nodes.js';
import { matchDefinitions, pathsOf, type NodeMatch } from './match-nodes.js';

/** 帳票1つを描いた結果。traces には、描いたすべての描画（ブラウザ・Java）の記録を入れる。 */
export interface RenderedForm {
  /** 描いた帳票定義（派生定義は、基の定義と重ねた後のもの）。 */
  readonly definition: FormDefinition;
  readonly traces: readonly RenderTrace[];
}

export interface ChangeComparison {
  /** すべての違い。isAllowed でないものが1つでもあれば不合格。 */
  readonly findings: readonly ChangeFinding[];
  /**
   * 許した違いのあった部品が、変更前か変更後に占める範囲。画像は、ここを除いて比べる。Java の記録から作り、Java で
   * 描いていないときだけブラウザの記録から作る（画像にする描画と同じ選び方）。ブラウザで流し込みの帳票を描いたときは、
   * 位置を測れないので空になる。
   */
  readonly allowedRegions: readonly PageRegion[];
  /** 保護した部品の範囲。allowedRegions と重なっていても、画像を比べる。 */
  readonly protectedRegions: readonly PageRegion[];
  /** 当てはまる違いのなかった許可。書き間違いか、不要になったもの。 */
  readonly unusedAllowances: readonly ChangeAllowance[];
  /** 変更許可の誤り（ない部品の指定、許可と保護の重なり）。1つでもあれば、違いがなくても不合格。 */
  readonly problems: readonly string[];
}

/** 許可の判定をする前の違い。node は、変更前か変更後の部品（部品でない項目では undefined）。 */
export type RawFinding = Omit<ChangeFinding, 'isAllowed' | 'isProtected' | 'count'> & {
  readonly node: DefinitionNode | undefined;
};

type AllowPlan = Pick<
  ChangePlan,
  'allow' | 'protect' | 'positionToleranceMm' | 'allowPageCountChange'
>;

/**
 * 承認済みの描画結果と、今の描画結果を比べる。同じ版の比較では plan を渡さず、違いをすべて不合格にする。
 * 帳票定義、描画の記録の順に比べる。画像は、呼び出し側が allowedRegions を除いて比べる。
 *
 * @example
 * const { findings } = compareChanges(approved, current, plan);
 * const problems = findings.filter(({ isAllowed }) => !isAllowed).map(formatChangeFinding);
 */
export function compareChanges(
  before: RenderedForm,
  after: RenderedForm,
  plan: AllowPlan = { allow: [] },
): ChangeComparison {
  const match = matchDefinitions(before.definition, after.definition);
  const tolerance = plan.positionToleranceMm ?? DEFAULT_POSITION_TOLERANCE_MM;
  const raw = [
    ...compareDefinitionNodes(before.definition, after.definition, match),
    ...compareRenderTraces(before.traces, after.traces, match, tolerance),
  ];
  const problems: string[] = [];
  const beforeNodes = [...match.pairs.map((pair) => pair.before), ...match.removed];
  const protectedNodes = resolveProtected(plan.protect ?? [], beforeNodes, problems);
  const protectedSettings = new Set((plan.protect ?? []).filter(isSetting).map(({ path }) => path));
  const allowances = plan.allow.map((allow) =>
    resolveAllowance(allow, { match, beforeNodes, protectedNodes, protectedSettings }, problems),
  );
  const usedAllowances = new Set<ChangeAllowance>();
  const changedNodes = new Set<DefinitionNode>();
  const findings = merged(raw).map(({ node, ...finding }): ChangeFinding => {
    const matching = allowances.filter((allowance) => permits(allowance, finding, node));
    for (const { allow } of matching) usedAllowances.add(allow);
    const isPageAllowed = finding.attribute === 'page' && plan.allowPageCountChange === true;
    const isProtected =
      node === undefined ? protectedSettings.has(finding.path) : protectedNodes.has(node);
    const isAllowed = !isProtected && (isPageAllowed || matching.length > 0);
    // 許可を書いただけの部品は、画像から除かない。除くと、許した違いのほかに起きた見た目の違いに気付けないため。
    if (isAllowed && node !== undefined && matching.length > 0) changedNodes.add(node);
    return { ...finding, isAllowed, isProtected };
  });
  return {
    findings,
    allowedRegions: regionsOf(before, after, match, changedNodes),
    protectedRegions: regionsOf(before, after, match, protectedNodes),
    unusedAllowances: plan.allow.filter((allow) => !usedAllowances.has(allow)),
    problems,
  };
}

/** 同じ部品の同じ属性の違いを1つにまとめる。1つの原因で、すべての行やページが違うことが多いため。 */
function merged(findings: readonly RawFinding[]): (RawFinding & { count: number })[] {
  const groups = new Map<string, RawFinding & { count: number }>();
  for (const finding of findings) {
    const { source, operation, path, attribute } = finding;
    const key = JSON.stringify([source, operation, path, attribute]);
    const found = groups.get(key);
    groups.set(key, found ? { ...found, count: found.count + 1 } : { ...finding, count: 1 });
  }
  return [...groups.values()];
}

/** 許可と、それが当てはまる部品（add は変更後、ほかは変更前）。 */
interface ResolvedAllowance {
  readonly allow: ChangeAllowance;
  readonly covered: ReadonlySet<DefinitionNode>;
}

interface NodeSets {
  readonly match: NodeMatch;
  readonly beforeNodes: readonly DefinitionNode[];
  readonly protectedNodes: ReadonlySet<DefinitionNode>;
  /** 保護した、部品でない項目の場所（/inputs など）。 */
  readonly protectedSettings: ReadonlySet<string | undefined>;
}

function resolveAllowance(
  allow: ChangeAllowance,
  { match, beforeNodes, protectedNodes, protectedSettings }: NodeSets,
  problems: string[],
): ResolvedAllowance {
  const target = findTarget(allow, allow.operation === 'add' ? match.added : beforeNodes);
  if (target === undefined) {
    if (!isSettingAllowance(allow)) {
      problems.push(`allow の部品がありません：${allow.operation} ${targetText(allow)}`);
    } else if (protectedSettings.has(allow.path)) {
      problems.push(`保護した項目の変更は許せません：${allow.path}`);
    }
    return { allow, covered: new Set() };
  }
  // add・remove は枠の中の部品も含む。change は指した部品だけ。
  const covered = allow.operation === 'change' ? [target] : withDescendants(target);
  for (const node of covered.filter((item) => protectedNodes.has(item))) {
    problems.push(`保護した部品の変更は許せません：${node.id ?? ''} ${node.path}`);
  }
  return { allow, covered: new Set(covered) };
}

function resolveProtected(
  targets: readonly ChangeTarget[],
  before: readonly DefinitionNode[],
  problems: string[],
): ReadonlySet<DefinitionNode> {
  const components = targets.filter((target) => !isSetting(target));
  const nodes = components.flatMap((target) => {
    const node = findTarget(target, before);
    if (node === undefined) problems.push(`protect の部品がありません：${targetText(target)}`);
    return node === undefined ? [] : withDescendants(node);
  });
  return new Set(nodes);
}

function permits(
  { allow, covered }: ResolvedAllowance,
  { operation, path, attribute }: Pick<RawFinding, 'operation' | 'path' | 'attribute'>,
  node: DefinitionNode | undefined,
): boolean {
  if (allow.operation !== operation) return false;
  if (node === undefined) return isSettingAllowance(allow) && allow.path === path;
  if (!covered.has(node)) return false;
  return operation !== 'change' || (allow.attributes ?? []).some((name) => name === attribute);
}

/** 部品ではない項目（/inputs など）の指定か。変更前になくても、足されたことを見つけられるので、誤りにしない。 */
function isSetting({ id, path }: ChangeTarget): boolean {
  return id === undefined && isSettingPath(path);
}

function isSettingAllowance({ operation, path, attributes }: ChangeAllowance): boolean {
  return operation === 'change' && path !== undefined && attributes === undefined;
}

function findTarget(
  { id, part = '', path }: ChangeTarget,
  nodes: readonly DefinitionNode[],
): DefinitionNode | undefined {
  if (id === undefined) return nodes.find((node) => node.path === path);
  const base = nodes.find((node) => node.id === id);
  return part === '' ? base : nodes.find((node) => node.path === `${base?.path}${part}`);
}

function targetText({ id, part = '', path }: ChangeTarget): string {
  return id === undefined ? (path ?? '') : `${id}${part}`;
}

/**
 * 部品が変更前と変更後に占める範囲。同じ場所（path）が変更前と変更後で別の部品を指すことがあるので、
 * それぞれの部品の場所で探す。
 */
function regionsOf(
  before: RenderedForm,
  after: RenderedForm,
  match: NodeMatch,
  nodes: ReadonlySet<DefinitionNode>,
): PageRegion[] {
  const { pairs, added } = match;
  const addedNodes = new Set(added);
  const paths = pathsOf(match);
  const olds = [...nodes].filter((node) => !addedNodes.has(node)).map(({ path }) => path);
  const news = [
    ...pairs.filter((pair) => nodes.has(pair.before)).map((pair) => pair.after.path),
    ...added.filter((node) => nodes.has(node)).map(({ path }) => path),
  ];
  return [
    ...regionsIn(before, new Set(olds), paths.before),
    ...regionsIn(after, new Set(news), paths.after),
  ];
}

function regionsIn(
  { traces }: RenderedForm,
  targets: ReadonlySet<string>,
  paths: ReadonlySet<string>,
): PageRegion[] {
  const usesJava = traces.some(({ renderer }) => renderer === 'java');
  return traces
    .filter(({ renderer }) => !usesJava || renderer === 'java')
    .flatMap(({ entries }) => entries)
    .flatMap(({ path, page, boundsMm }) =>
      page !== null && boundsMm && targets.has(ownerPathOf(path, paths))
        ? [{ page, boundsMm }]
        : [],
    );
}
