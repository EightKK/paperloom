import type { RenderTrace, TraceBounds, TraceEntry } from '@paperloom/core';
import type { RawFinding } from './compare-changes.js';
import type { ChangeAttribute } from './change-plan.js';
import { ownerPathOf, stableJson, type DefinitionNode } from './definition-nodes.js';
import { pathsOf, type NodeMatch } from './match-nodes.js';

/** 記録の小数は丸めてあるので、許す差ちょうどを、計算の誤差で違いにしない。 */
const ROUNDING_MM = 1e-6;

/** 記録の1件と、その部品。 */
interface Located {
  readonly entry: TraceEntry;
  /** 変更前の部品。変更前の部品と対応しないものは、足した・消したものとして別に知らせる。 */
  readonly node: DefinitionNode;
}

/** 同じ描画の記録どうしを比べる。片方にしかない描画の記録は、比べられないので違いにする。 */
export function compareRenderTraces(
  before: readonly RenderTrace[],
  after: readonly RenderTrace[],
  match: NodeMatch,
  toleranceMm: number,
): RawFinding[] {
  const renderers = new Set([...before, ...after].map(({ renderer }) => renderer));
  return [...renderers].flatMap((renderer) => {
    const [old, fresh] = [before, after].map((traces) =>
      traces.find((trace) => trace.renderer === renderer),
    );
    if (old === undefined || fresh === undefined) {
      return [pageFinding(renderer, '', old && '記録あり', fresh && '記録あり')];
    }
    return compareTrace(old, fresh, match, toleranceMm);
  });
}

function compareTrace(
  before: RenderTrace,
  after: RenderTrace,
  match: NodeMatch,
  toleranceMm: number,
): RawFinding[] {
  const { renderer } = before;
  const { pairs } = match;
  const paths = pathsOf(match);
  const oldNodes = new Map(pairs.map((pair) => [pair.before.path, pair.before]));
  const newNodes = new Map(pairs.map((pair) => [pair.after.path, pair.before]));
  const olds = groupsOf(before, oldNodes, paths.before);
  const news = groupsOf(after, newNodes, paths.after);
  const keys = [...new Set([...olds.keys(), ...news.keys()])];
  return [
    ...comparePages(before, after, match),
    ...keys.flatMap((key) =>
      pairEntries(olds.get(key) ?? [], news.get(key) ?? []).flatMap(([old, fresh]) =>
        compareEntry(renderer, old, fresh, toleranceMm),
      ),
    ),
  ];
}

function comparePages(before: RenderTrace, after: RenderTrace, match: NodeMatch): RawFinding[] {
  const { renderer } = before;
  if (before.pageCount !== after.pageCount) {
    return [pageFinding(renderer, '', before.pageCount, after.pageCount)];
  }
  const moved = new Map(match.pairs.map((pair) => [pair.before.path, pair.after.path]));
  const breaks = before.pageBreaks?.map((item) =>
    item.path === undefined ? item : { ...item, path: moved.get(item.path) ?? item.path },
  );
  const isSame = stableJson(breaks ?? null) === stableJson(after.pageBreaks);
  return isSame ? [] : [pageFinding(renderer, '/pageBreaks', breaks, after.pageBreaks)];
}

function pageFinding(
  source: RenderTrace['renderer'],
  path: string,
  before: unknown,
  after: unknown,
): RawFinding {
  return { operation: 'change', source, path, attribute: 'page', before, after, node: undefined };
}

/** 部品・件・部・面・行が同じ記録をまとめる。ページは、部品が動いたことを見つけるために、鍵に入れない。 */
function groupsOf(
  trace: RenderTrace,
  nodes: ReadonlyMap<string, DefinitionNode>,
  paths: ReadonlySet<string>,
) {
  const groups = new Map<string, Located[]>();
  for (const entry of trace.entries) {
    const path = ownerPathOf(entry.path, paths);
    const node = nodes.get(path);
    // 足した・消した部品。帳票定義の違いとして、別に知らせる。
    if (node === undefined) continue;
    const { recordIndex, copyId, slotIndex, rowIndex, continued } = entry;
    const part = entry.path.slice(path.length);
    const key = stableJson([node.path, part, recordIndex, copyId, slotIndex, rowIndex, continued]);
    groups.set(key, [...(groups.get(key) ?? []), { entry, node }]);
  }
  return groups;
}

type EntryPair = readonly [Located | undefined, Located | undefined];

/** 同じページのものどうしを先に組にし、残りを順に組にする（ページごとに繰り返す部品があるため）。 */
function pairEntries(olds: readonly Located[], news: readonly Located[]): EntryPair[] {
  const rest = [...news];
  const pairs: EntryPair[] = [];
  const unpaired: Located[] = [];
  for (const old of olds) {
    const index = rest.findIndex(({ entry }) => entry.page === old.entry.page);
    if (index < 0) unpaired.push(old);
    else pairs.push([old, rest.splice(index, 1)[0]]);
  }
  const length = Math.max(unpaired.length, rest.length);
  return [
    ...pairs,
    ...Array.from({ length }, (_, index): EntryPair => [unpaired[index], rest[index]]),
  ];
}

function compareEntry(
  source: RenderTrace['renderer'],
  before: Located | undefined,
  after: Located | undefined,
  toleranceMm: number,
): RawFinding[] {
  const node = before?.node ?? after?.node;
  if (node === undefined) return [];
  const page = before?.entry.page ?? after?.entry.page ?? undefined;
  const change = (
    attribute: ChangeAttribute | 'page',
    [old, fresh]: readonly [unknown, unknown],
  ): RawFinding => ({
    ...{ operation: 'change', source, id: node.id, path: node.path, attribute },
    ...{ before: old, after: fresh, page, node },
  });
  const [a, b] = [before?.entry, after?.entry];
  if (a === undefined || b === undefined) return [change('page', [a?.page, b?.page])];
  if (a.visible !== b.visible || a.hiddenReason !== b.hiddenReason) {
    return [change('visibility', [a.hiddenReason ?? '表示', b.hiddenReason ?? '表示'])];
  }
  return differencesOf(a, b, toleranceMm).map(([attribute, name]) =>
    change(attribute, [a[name], b[name]]),
  );
}

type Difference = readonly [ChangeAttribute | 'page', keyof TraceEntry];

/** 値がまったく同じでなければならない項目。 */
const EXACT: readonly Difference[] = [
  ['page', 'page'],
  ['style', 'type'],
  ['source', 'sourceField'],
  ['text', 'value'],
  ['text', 'displayText'],
  ['font', 'fontPt'],
];

function differencesOf(a: TraceEntry, b: TraceEntry, toleranceMm: number): Difference[] {
  const isBoundsClose = (names: readonly (keyof TraceBounds)[]) =>
    isClose(a.boundsMm, b.boundsMm, names, toleranceMm);
  const isOverflowClose = isClose(a.overflowMm, b.overflowMm, ['width', 'height'], toleranceMm);
  return [
    ...EXACT.filter(([, name]) => stableJson(a[name] ?? null) !== stableJson(b[name] ?? null)),
    ...(isBoundsClose(['x', 'y']) ? [] : [['position', 'boundsMm'] as const]),
    ...(isBoundsClose(['width', 'height']) ? [] : [['size', 'boundsMm'] as const]),
    ...(isOverflowClose ? [] : [['overflow', 'overflowMm'] as const]),
  ];
}

/** 長さを、許す差の中で比べる。片方だけが測れない（ない）ときは違いにする。 */
function isClose<Name extends string>(
  a: Readonly<Partial<Record<Name, number | undefined>>> | null | undefined,
  b: Readonly<Partial<Record<Name, number | undefined>>> | null | undefined,
  names: readonly Name[],
  toleranceMm: number,
): boolean {
  if (!a || !b) return (a ?? null) === (b ?? null);
  return names.every((name) => {
    const [left, right] = [a[name], b[name]];
    if (left === undefined || right === undefined) return left === right;
    return Math.abs(left - right) <= toleranceMm + ROUNDING_MM;
  });
}
