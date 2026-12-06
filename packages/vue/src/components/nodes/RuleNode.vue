<script setup lang="ts">
import { DEFAULTS, type RuleComponent } from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps } from '../../injection.js';
import { mm } from '../../layout/css-units.js';
import { dashArrayOf, lineCapOf } from '../../layout/stroke.js';

const props = defineProps(nodeProps<RuleComponent>());

// 幅は親いっぱいで mm の数値が決まらないので、SVG の長さに単位付きの値を使う。
const thicknessMm = computed(() => props.node.thicknessMm ?? DEFAULTS.lineMm);
const style = computed(() => props.node.style ?? DEFAULTS.lineStyle);
const dashArray = computed(() => {
  const dash = dashArrayOf(style.value, thicknessMm.value);
  return dash
    ?.split(' ')
    .map((length) => mm(Number(length)))
    .join(' ');
});
</script>

<template>
  <svg class="pl-rule" :style="{ height: mm(thicknessMm) }" :data-pl-path="path" aria-hidden="true">
    <line
      x1="0"
      y1="50%"
      x2="100%"
      y2="50%"
      :stroke="node.color ?? DEFAULTS.lineColor"
      :stroke-width="mm(thicknessMm)"
      :stroke-dasharray="dashArray"
      :stroke-linecap="lineCapOf(style)"
    />
  </svg>
</template>
