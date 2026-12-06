import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { effectScope, nextTick, ref, type EffectScope } from 'vue';
import { useNaturalSize } from '../src/use-natural-size.js';

/**
 * 帳票の要素の大きさを測る。要素は、描ける帳票定義を読み込むと現れ、誤りがあると消える。
 * 消えると Vue はテンプレートの ref を null にするので、null を測ろうとして例外にならず、
 * 定義を直して要素が戻ったら測り直すことを確かめる。
 */

/** ブラウザと同じく、要素でないものを渡すと例外にする ResizeObserver。 */
class FakeResizeObserver {
  static readonly observed = new Set<object>();

  observe(target: unknown): void {
    FakeResizeObserver.observed.add(FakeResizeObserver.element(target));
  }

  unobserve(target: unknown): void {
    FakeResizeObserver.observed.delete(FakeResizeObserver.element(target));
  }

  disconnect(): void {
    FakeResizeObserver.observed.clear();
  }

  private static element(target: unknown): object {
    if (typeof target !== 'object' || target === null) {
      throw new TypeError(
        "Failed to execute 'observe' on 'ResizeObserver': parameter 1 is not of type 'Element'.",
      );
    }
    return target;
  }
}

let scope: EffectScope;

beforeEach(() => {
  FakeResizeObserver.observed.clear();
  vi.stubGlobal('ResizeObserver', FakeResizeObserver);
  scope = effectScope();
});

afterEach(() => {
  scope.stop();
  vi.unstubAllGlobals();
});

describe('useNaturalSize', () => {
  it('要素が消えて（null になって）も例外にせず、戻った要素を測り直す', async () => {
    const element = ref<HTMLElement | null>();
    scope.run(() => useNaturalSize(element));
    const first = {} as HTMLElement;
    element.value = first;
    await nextTick();
    expect([...FakeResizeObserver.observed]).toEqual([first]);

    element.value = null;
    await nextTick();
    expect([...FakeResizeObserver.observed]).toEqual([]);

    const second = {} as HTMLElement;
    element.value = second;
    await nextTick();
    expect([...FakeResizeObserver.observed]).toEqual([second]);
  });

  it('使い終わったら測るのをやめる', async () => {
    const element = ref<HTMLElement | null>({} as HTMLElement);
    scope.run(() => useNaturalSize(element));
    await nextTick();
    expect(FakeResizeObserver.observed.size).toBe(1);
    scope.stop();
    expect(FakeResizeObserver.observed.size).toBe(0);
  });
});
