<script setup lang="ts">
import { DEFAULTS, type StackComponent } from '@paperloom/core';
import { nodeProps } from '../../injection.js';
import { mm } from '../../layout/css-units.js';
import { placementStyle } from '../../layout/placement-style.js';
import ComponentNode from '../ComponentNode.vue';

defineProps(nodeProps<StackComponent>());
</script>

<template>
  <div
    class="pl-stack"
    :style="[placementStyle(node, placement), { gap: mm(node.gapMm ?? DEFAULTS.gapMm) }]"
    :data-pl-path="path"
  >
    <ComponentNode
      v-for="(child, index) in node.children"
      :key="index"
      :node="child"
      :path="`${path}/children/${index}`"
      placement="stack"
    />
  </div>
</template>
