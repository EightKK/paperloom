<script setup lang="ts">
import { computed, type CSSProperties, type PropType } from 'vue';
import type { OverlayItem, PixelBox, SheetInfo } from '../inspect/measure-sheet.js';
import { positionLabelOf } from '../inspect/item-position.js';
import {
  isLabelAlwaysShown,
  isStructural,
  overlayKindOf,
  overlayLabelOf,
  type OverlayKind,
} from '../inspect/overlay-label.js';
import { formatCapacity } from '../inspect/text-capacity.js';
import type { OverlayOptions } from '../overlay-options.js';

/**
 * 描画した帳票の上に、部品の枠と札（項目名・入る文字数の目安）を重ねる。
 * 位置は等倍の px で受け取り、帳票と同じ拡大率の中に置くので、拡大しても測り直さなくてよい。
 */
const props = defineProps({
  items: { type: Array as PropType<readonly OverlayItem[]>, required: true },
  sheets: { type: Array as PropType<readonly SheetInfo[]>, required: true },
  options: { type: Object as PropType<OverlayOptions>, required: true },
  selected: { type: Object as PropType<OverlayItem>, default: undefined },
  /** 札の文字を拡大率に関係なく読める大きさにするため、拡大率で割る。 */
  zoom: { type: Number, required: true },
});

const emit = defineEmits<{ select: [item: OverlayItem] }>();

const visibleItems = computed(() =>
  props.items
    .map((item) => ({ item, kind: overlayKindOf(item.summary) }))
    .filter(({ item, kind }) => isVisible(kind) || item.overflowMm !== undefined),
);

function isVisible(kind: OverlayKind): boolean {
  if (isStructural(kind)) return props.options.structure;
  return kind === 'cell' ? props.options.cells : props.options.outlines;
}

/** 用紙の上に出す見出し。何ページ目かと、改ページの理由。 */
function sheetLabelOf({ label, breakReason }: SheetInfo): string {
  return breakReason === undefined ? label : `${label}（改ページの理由：${breakReason}）`;
}

function styleOf({ x, y, width, height }: PixelBox): CSSProperties {
  return { left: `${x}px`, top: `${y}px`, width: `${width}px`, height: `${height}px` };
}

function tooltipOf(item: OverlayItem): string {
  const lines = [
    overlayLabelOf(item.summary, undefined, false),
    positionLabelOf(item.position),
    item.path,
  ].filter((line) => line !== '');
  if (item.capacity !== undefined) lines.push(`入る目安：${formatCapacity(item.capacity)}`);
  if (item.overflowMm !== undefined) lines.push('枠に収まっていません');
  return lines.join('\n');
}
</script>

<template>
  <div class="overlay" :style="{ '--overlay-zoom': zoom }">
    <button
      v-for="{ item, kind } in visibleItems"
      :key="item.key"
      type="button"
      class="overlay__box"
      :class="[
        `overlay__box--${kind}`,
        {
          'overlay__box--selected': item.key === selected?.key,
          // 同じ部品をほかのページや行に描いたもの。
          'overlay__box--same': item.key !== selected?.key && item.path === selected?.path,
          'overlay__box--overflow': item.overflowMm !== undefined,
        },
      ]"
      :style="styleOf(item.box)"
      :title="tooltipOf(item)"
      @click.stop="emit('select', item)"
    >
      <span
        v-if="options.labels && !isStructural(kind)"
        class="overlay__label"
        :class="{ 'overlay__label--on-hover': !isLabelAlwaysShown(kind) }"
        >{{ overlayLabelOf(item.summary, item.capacity, options.capacity) }}</span
      >
    </button>
    <!-- 選んだ部品に実際に描いた文字の範囲。枠との差を見せる。 -->
    <div v-if="selected?.textBox" class="overlay__text" :style="styleOf(selected.textBox)"></div>
    <template v-for="sheet in sheets" :key="sheet.sheetNumber">
      <div
        v-if="sheet.sheetNumber > 1 && sheetLabelOf(sheet) !== ''"
        class="overlay__sheet"
        :style="{ left: `${sheet.box.x}px`, top: `${sheet.box.y}px` }"
      >
        {{ sheetLabelOf(sheet) }}
      </div>
    </template>
  </div>
</template>
