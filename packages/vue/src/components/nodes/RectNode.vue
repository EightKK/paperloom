<script setup lang="ts">
import { DEFAULTS, type RectComponent } from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps } from '../../injection.js';
import { placementStyle } from '../../layout/placement-style.js';
import { insetRect, viewBoxOf } from '../../layout/stroke.js';

const props = defineProps(nodeProps<RectComponent>());

// 塗りと枠線を SVG で描く。CSS の枠線は印刷で太さが丸められるため（layout/stroke.ts）。
const strokeMm = computed(() =>
  props.node.stroke === undefined ? 0 : (props.node.strokeWidthMm ?? DEFAULTS.lineMm),
);
const widthMm = computed(() => props.node.widthMm ?? 0);
const heightMm = computed(() => props.node.heightMm ?? 0);
const shape = computed(() => insetRect(widthMm.value, heightMm.value, strokeMm.value));
</script>

<template>
  <div
    class="pl-rect"
    :style="placementStyle(node, placement)"
    :data-pl-path="path"
    aria-hidden="true"
  >
    <svg :viewBox="viewBoxOf(widthMm, heightMm)" preserveAspectRatio="none">
      <rect
        :x="shape.xMm"
        :y="shape.yMm"
        :width="shape.widthMm"
        :height="shape.heightMm"
        :rx="node.radiusMm"
        :fill="node.fill ?? 'none'"
        :stroke="node.stroke ?? 'none'"
        :stroke-width="strokeMm"
      />
    </svg>
  </div>
</template>
