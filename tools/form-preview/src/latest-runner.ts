/**
 * 続けて頼んだ非同期の処理のうち、最後に頼んだものの結果だけを使う。
 * 前に頼んだ処理が後から終わると、新しい結果を古い結果で上書きしてしまうため
 * （印字データを選び直したときの帳票の読み込み、読み先を切り替えたときの索引の作り直し）。
 */

/** 頼んだ処理の結果。後から別の処理を頼んでいれば superseded で、結果は捨てる。 */
export type LatestOutcome<T> =
  | { readonly kind: 'done'; readonly value: T }
  | { readonly kind: 'failed'; readonly message: string }
  | { readonly kind: 'superseded' };

export type LatestRunner = <T>(task: () => Promise<T>) => Promise<LatestOutcome<T>>;

/**
 * 処理を頼む関数を作る。失敗も結果として返すので、最後に頼んだ処理の失敗だけを画面に出せる。
 *
 * @example
 * const runLatest = createLatestRunner();
 * const outcome = await runLatest(() => loadPreview(source, path, choice));
 * if (outcome.kind === 'superseded') return;
 */
export function createLatestRunner(): LatestRunner {
  let requestCount = 0;
  return async <T>(task: () => Promise<T>): Promise<LatestOutcome<T>> => {
    const request = ++requestCount;
    let outcome: LatestOutcome<T>;
    try {
      outcome = { kind: 'done', value: await task() };
    } catch (error) {
      outcome = { kind: 'failed', message: error instanceof Error ? error.message : String(error) };
    }
    return request === requestCount ? outcome : { kind: 'superseded' };
  };
}
