<script setup lang="ts">
import { computed, type PropType } from 'vue';
import type { OverlayItem } from '../inspect/measure-sheet.js';
import {
  isLabelAlwaysShown,
  isStructural,
  overlayKindOf,
  overlayLabelOf,
} from '../inspect/overlay-label.js';
import { formatCapacity } from '../inspect/text-capacity.js';
import type { OverlayOptions } from '../overlay-options.js';

/**
 * 描画した帳票の上に、部品の枠と札（項目名・入る文字数の目安）を重ねる。
 * 位置は等倍の px で受け取り、帳票と同じ拡大率の中に置くので、拡大しても測り直さなくてよい。
 */
const props = defineProps({
  items: { type: Array as PropType<readonly OverlayItem[]>, required: true },
  options: { type: Object as PropType<OverlayOptions>, required: true },
  overflowPaths: { type: Object as PropType<ReadonlySet<string>>, required: true },
  selectedPath: { type: String, default: undefined },
  /** 札の文字を拡大率に関係なく読める大きさにするため、拡大率で割る。 */
  zoom: { type: Number, required: true },
});

const emit = defineEmits<{ select: [item: OverlayItem] }>();

const visibleItems = computed(() =>
  props.items
    .map((item) => ({ item, kind: overlayKindOf(item.summary) }))
    .filter(({ kind }) => (isStructural(kind) ? props.options.structure : props.options.outlines)),
);

function tooltipOf(item: OverlayItem): string {
  const lines = [overlayLabelOf(item.summary, undefined, false), item.path];
  if (item.capacity !== undefined) lines.push(`入る目安：${formatCapacity(item.capacity)}`);
  if (props.overflowPaths.has(item.path)) lines.push('枠に収まっていません');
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
          'overlay__box--selected': item.path === selectedPath,
          'overlay__box--overflow': overflowPaths.has(item.path),
        },
      ]"
      :style="{
        left: `${item.box.x}px`,
        top: `${item.box.y}px`,
        width: `${item.box.width}px`,
        height: `${item.box.height}px`,
      }"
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
  </div>
</template>
