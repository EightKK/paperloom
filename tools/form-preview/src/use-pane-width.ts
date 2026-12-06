import { onBeforeUnmount, ref, type Ref } from 'vue';
import {
  clampPaneWidth,
  draggedPaneWidth,
  PANE_KEY_STEP_PX,
  parseSavedWidth,
} from './pane-width.js';
import { usePersistedRef } from './use-persisted-ref.js';

/** 欄の幅と、境目（PaneSplitter.vue）の操作。 */
export interface PaneWidthControl {
  /** 欄の幅（px）。 */
  readonly width: Readonly<Ref<number>>;
  /** 境目をドラッグしている間 true。 */
  readonly isDragging: Readonly<Ref<boolean>>;
  readonly startDrag: (event: PointerEvent) => void;
  readonly onKeydown: (event: KeyboardEvent) => void;
  /** 既定の幅に戻す。 */
  readonly reset: () => void;
}

/**
 * 欄の幅を、境目のドラッグ（またはキーボードの ←→）で変える。幅は次に開いたときのために覚えておく。
 * 境目をダブルクリックすると既定の幅に戻す。
 */
export function usePaneWidth(
  storageKey: string,
  defaultPx: number,
  side: 'left' | 'right',
): PaneWidthControl {
  const width = usePersistedRef(storageKey, (saved) =>
    parseSavedWidth(saved, defaultPx, innerWidth),
  );
  const isDragging = ref(false);

  function startDrag(event: PointerEvent): void {
    if (event.button !== 0) return;
    const startX = event.clientX;
    const startWidth = width.value;
    isDragging.value = true;
    trackPointer(
      event,
      (x) => (width.value = draggedPaneWidth(startWidth, startX, x, side, innerWidth)),
      () => (isDragging.value = false),
    );
  }

  function onKeydown(event: KeyboardEvent): void {
    const direction = { ArrowLeft: -1, ArrowRight: 1 }[event.key];
    if (direction === undefined) return;
    const widen = side === 'left' ? direction : -direction;
    width.value = clampPaneWidth(width.value + widen * PANE_KEY_STEP_PX, innerWidth);
    event.preventDefault();
  }

  function reset(): void {
    width.value = clampPaneWidth(defaultPx, innerWidth);
  }

  // 画面を狭くしたときに、欄が中央を潰さないよう幅を収め直す。
  const onResize = () => {
    width.value = clampPaneWidth(width.value, innerWidth);
  };
  addEventListener('resize', onResize);
  onBeforeUnmount(() => removeEventListener('resize', onResize));

  return { width, isDragging, startDrag, onKeydown, reset };
}

/**
 * 押したポインタを、離すまで追う。境目から外れても追えるよう、ポインタを押した要素に結び付ける。
 */
function trackPointer(
  event: PointerEvent,
  onMove: (clientX: number) => void,
  onEnd: () => void,
): void {
  const handle = event.currentTarget as HTMLElement;
  handle.setPointerCapture(event.pointerId);
  const move = (next: PointerEvent) => onMove(next.clientX);
  const end = () => {
    onEnd();
    handle.removeEventListener('pointermove', move);
    handle.removeEventListener('pointerup', end);
    handle.removeEventListener('pointercancel', end);
  };
  handle.addEventListener('pointermove', move);
  handle.addEventListener('pointerup', end);
  handle.addEventListener('pointercancel', end);
  event.preventDefault();
}
