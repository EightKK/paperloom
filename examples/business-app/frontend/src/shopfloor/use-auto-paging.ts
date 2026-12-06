import { onBeforeUnmount, ref, watch, type Ref } from 'vue';

/**
 * 止まる位置の誤差（px）。拡大・縮小の端数で、止まる位置や最後まで送れる距離がわずかにずれても、
 * 同じ位置として扱うため。
 */
const TOLERANCE_PX = 2;

/**
 * ページ送りで止まる位置（scrollTop）の一覧。先頭は必ず 0。
 *
 * @param starts 各ページの先頭の位置の候補（昇順）。1ページ全体を見せるときは描いた各用紙の上端
 * @param maxScroll 最後まで送れる距離（scrollHeight - clientHeight）。超える候補はここにまとめ、
 *   最後のページで帳票の終わりまで見えるようにする
 */
export function pageStops(starts: readonly number[], maxScroll: number): number[] {
  const stops = [0];
  let last = 0;
  for (const start of [...starts, maxScroll]) {
    const top = Math.min(start, maxScroll);
    if (top - last > TOLERANCE_PX) {
      stops.push(top);
      last = top;
    }
  }
  return stops;
}

/** scrollTop がどのページか（1から）。止まる位置を少し過ぎていても、そのページとみなす。 */
export function pageAt(stops: readonly number[], scrollTop: number): number {
  const index = stops.findLastIndex((top) => scrollTop + TOLERANCE_PX >= top);
  return Math.max(index, 0) + 1;
}

/** 一定の量（px）ずつ送るときの、各ページの先頭の位置。幅に合わせて表示するときに使う。 */
export function evenStarts(stepPx: number, maxScroll: number): number[] {
  // 送る量が 0 に近いと位置を作りすぎるので、1回に少なくとも1px は送る。
  const step = Math.max(stepPx, 1);
  const starts: number[] = [];
  for (let top = step; top < maxScroll; top += step) starts.push(top);
  return starts;
}

/**
 * モニタのページ送り。帳票は画面では用紙を縦に並べて描かれるので、一定の間隔で次のページの位置まで送り、
 * 最後まで来たら先頭へ戻る。
 *
 * @param starts 各ページの先頭の位置の候補を返す関数（引数は最後まで送れる距離）。用紙のあいだの余白や
 *   拡大・縮小は CSS で決まるので、1ページ全体を見せるときは、計算せずに描いた用紙の位置を測って返す
 */
export function useAutoPaging(
  scroller: Ref<HTMLElement | undefined>,
  intervalSec: Ref<number>,
  starts: (maxScroll: number) => readonly number[],
) {
  const page = ref(1);
  const pageCount = ref(1);
  let stops: readonly number[] = [0];
  let timer: ReturnType<typeof setInterval> | undefined;

  /** 止まる位置を測り直し、ページの数と、いまどのページを見ているかを出す。 */
  function measure(): void {
    const element = scroller.value;
    if (element === undefined) return;
    const maxScroll = Math.max(0, element.scrollHeight - element.clientHeight);
    stops = pageStops(starts(maxScroll), maxScroll);
    pageCount.value = stops.length;
    page.value = pageAt(stops, element.scrollTop);
  }

  function next(): void {
    const element = scroller.value;
    if (element === undefined) return;
    measure();
    // 最後のページなら先頭へ戻る。stops の index は「次のページ番号 - 1」。
    const index = page.value >= pageCount.value ? 0 : page.value;
    element.scrollTo({ top: stops[index] ?? 0, behavior: 'smooth' });
    page.value = index + 1;
  }

  function restart(): void {
    clearInterval(timer);
    timer = undefined;
    if (intervalSec.value > 0) timer = setInterval(next, intervalSec.value * 1000);
  }

  watch(intervalSec, restart, { immediate: true });
  onBeforeUnmount(() => clearInterval(timer));
  return { page, pageCount, measure, next, restart };
}
