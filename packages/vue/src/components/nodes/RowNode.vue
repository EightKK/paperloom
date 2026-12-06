<script setup lang="ts">
import { DEFAULTS, type RowComponent } from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps } from '../../injection.js';
import { mm } from '../../layout/css-units.js';
import { placementStyle } from '../../layout/placement-style.js';
import ComponentNode from '../ComponentNode.vue';

const props = defineProps(nodeProps<RowComponent>());

const ALIGN_ITEMS = {
  top: 'flex-start',
  middle: 'center',
  bottom: 'flex-end',
  stretch: 'stretch',
} as const;

const rowStyle = computed(() => ({
  gap: mm(props.node.gapMm ?? DEFAULTS.gapMm),
  alignItems: ALIGN_ITEMS[props.node.verticalAlign ?? DEFAULTS.verticalAlign],
}));
</script>

<template>
  <div class="pl-row" :style="[placementStyle(node, placement), rowStyle]" :data-pl-path="path">
    <ComponentNode
      v-for="(child, index) in node.children"
      :key="index"
      :node="child"
      :path="`${path}/children/${index}`"
      placement="row"
    />
  </div>
</template>
