<script setup lang="ts">
import { DEFAULTS, type TextComponent } from '@paperloom/core';
import { computed, type PropType } from 'vue';
import type { Placement } from '@paperloom/core';
import { mm } from '../../layout/css-units.js';
import { placementStyle } from '../../layout/placement-style.js';
import { cellCharacters, cellDividersMm } from '../../layout/text-cells.js';
import { textBoxStyle, textContentStyle } from '../../layout/text-style.js';

/** 1文字ずつ同じ幅の枠に入れて描く文字（text の cells）。 */
const props = defineProps({
  node: { type: Object as PropType<TextComponent>, required: true },
  path: { type: String, required: true },
  placement: { type: String as PropType<Placement>, required: true },
  text: { type: String, required: true },
});

// TextNode は cells があるときだけこの部品を使う。
const cells = computed(() => props.node.cells ?? { count: 1 });
// 幅は placement-rule で必須にしている。
const widthMm = computed(() => props.node.widthMm ?? 0);
const heightMm = computed(() => props.node.heightMm ?? 0);
const characters = computed(() => cellCharacters(props.text, cells.value));
const cellWidth = computed(() => mm(widthMm.value / cells.value.count));
const lineMm = computed(() => cells.value.lineMm);
const lineColor = computed(() => cells.value.lineColor ?? DEFAULTS.lineColor);
const dividers = computed(() => cellDividersMm(widthMm.value, cells.value.count));
</script>

<template>
  <div
    class="pl-text pl-text--cells"
    :style="[placementStyle(node, placement), textBoxStyle(node)]"
    :data-pl-path="path"
    data-pl-check="overflow"
  >
    <span class="pl-cells" :style="textContentStyle(node, node.fontPt ?? DEFAULTS.fontPt)">
      <span
        v-for="(character, index) in characters"
        :key="index"
        class="pl-cells__cell"
        :style="{ width: cellWidth }"
        >{{ character }}</span
      >
    </span>
    <svg
      v-if="lineMm !== undefined"
      class="pl-cells__lines"
      :viewBox="`0 0 ${widthMm} ${heightMm}`"
      preserveAspectRatio="none"
      aria-hidden="true"
    >
      <rect
        :x="lineMm / 2"
        :y="lineMm / 2"
        :width="widthMm - lineMm"
        :height="heightMm - lineMm"
        fill="none"
        :stroke="lineColor"
        :stroke-width="lineMm"
      />
      <line
        v-for="x in dividers"
        :key="x"
        :x1="x"
        :x2="x"
        y1="0"
        :y2="heightMm"
        :stroke="lineColor"
        :stroke-width="lineMm"
      />
    </svg>
  </div>
</template>
