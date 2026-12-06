import { createError, toJsonPointer, type Issue } from './issue.js';

/**
 * JSON の入れ子（オブジェクトと配列）の深さの上限。いちばん外側のオブジェクトを1段目と数える。
 * zod の検証は入れ子を再帰でたどるので、深すぎる入力（box を数百段入れ子にしたものなど）では
 * 呼び出しの深さの上限を超えて例外を投げる。帳票定義で使う深さ（box の入れ子1段で2段）より十分大きくとり、
 * 形を確かめる前にこの深さで打ち切る。Java の検証も同じ上限で同じ場所を返す。
 */
export const MAX_NESTING_DEPTH = 100;

/** たどる途中のオブジェクトか配列。場所（JSON Pointer）は、見つけたときだけ親をたどって作る。 */
interface Container {
  readonly value: object;
  readonly depth: number;
  readonly parent: Container | undefined;
  readonly key: string;
}

/**
 * 入れ子が深すぎる最初の場所（文書の順にたどって最初に見つかった、上限を超える段のオブジェクトか配列）を
 * schema.invalid で返す。深すぎなければ undefined。
 * 再帰を使わずにたどるので、どれほど深い入力でも例外を投げない。
 */
export function findTooDeepNesting(input: unknown): Issue | undefined {
  if (!isContainer(input)) {
    return undefined;
  }
  const stack: Container[] = [{ value: input, depth: 1, parent: undefined, key: '' }];
  for (let current = stack.pop(); current !== undefined; current = stack.pop()) {
    if (current.depth > MAX_NESTING_DEPTH) {
      return createError(
        'schema.invalid',
        pointerOf(current),
        `入れ子が深すぎます（${MAX_NESTING_DEPTH} 段まで）`,
      );
    }
    // 子の多い配列でも引数の数の上限に当たらないよう、展開（...）せずに1つずつ積む。
    for (const child of childrenOf(current)) stack.push(child);
  }
  return undefined;
}

/** 子のオブジェクトと配列。文書の順にたどるため、後の子を先に（積む順に）並べる。 */
function childrenOf(parent: Container): Container[] {
  return Object.entries(parent.value)
    .reverse()
    .flatMap(([key, child]) =>
      isContainer(child) ? [{ value: child, depth: parent.depth + 1, parent, key }] : [],
    );
}

function isContainer(value: unknown): value is object {
  return typeof value === 'object' && value !== null;
}

function pointerOf(container: Container): string {
  const keys: string[] = [];
  let node = container;
  while (node.parent !== undefined) {
    keys.push(node.key);
    node = node.parent;
  }
  return toJsonPointer(keys.reverse());
}
