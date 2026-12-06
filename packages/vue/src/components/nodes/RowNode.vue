<script setup lang="ts">
import { DEFAULTS, type RowComponent } from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps } from '../../injection.js';
import { mm } from '../../layout/css-units.js';
import { placementStyle } from '../../layout/placement-style.js';
import { FLEX_ALIGN_BY_VERTICAL_ALIGN } from '../../layout/text-style.js';
import ComponentNode from '../ComponentNode.vue';

const props = defineProps(nodeProps<RowComponent>());

/** 子の縦方向の揃え。row だけは、子を row の高さに伸ばす stretch も選べる。 */
const ALIGN_ITEMS = { ...FLEX_ALIGN_BY_VERTICAL_ALIGN, stretch: 'stretch' } as const;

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
