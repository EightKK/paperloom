import { onScopeDispose, ref, watch, type Ref } from 'vue';

/** 等倍の大きさ（px）。 */
export interface NaturalSize {
  readonly width: number;
  readonly height: number;
}

/**
 * 要素の等倍の大きさ（拡大の transform の影響を受けない大きさ）を ResizeObserver で測る。
 *
 * 帳票の要素は、描ける帳票定義を読み込むと現れ、誤りがあると消える。消えると Vue はテンプレートの ref を
 * undefined ではなく null にするので、どちらも「要素がない」として扱う。null を observe・unobserve すると
 * 例外になり、定義を直して要素が戻っても測り直さなくなる。
 *
 * @example const natural = useNaturalSize(scaled); // scaled はテンプレートの ref
 */
export function useNaturalSize(element: Readonly<Ref<HTMLElement | null | undefined>>) {
  const size = ref<NaturalSize>({ width: 0, height: 0 });
  const observer = new ResizeObserver(([entry]) => {
    if (entry !== undefined) {
      size.value = { width: entry.contentRect.width, height: entry.contentRect.height };
    }
  });
  watch(
    element,
    (current, previous) => {
      if (isPresent(previous)) observer.unobserve(previous);
      if (isPresent(current)) observer.observe(current);
    },
    { flush: 'post', immediate: true },
  );
  onScopeDispose(() => observer.disconnect());
  return size;
}

function isPresent(element: HTMLElement | null | undefined): element is HTMLElement {
  return element !== undefined && element !== null;
}
