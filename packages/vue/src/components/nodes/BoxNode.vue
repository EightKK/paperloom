<script setup lang="ts">
import { DEFAULTS, type BoxComponent } from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps } from '../../injection.js';
import { mm } from '../../layout/css-units.js';
import { placementStyle } from '../../layout/placement-style.js';
import ComponentNode from '../ComponentNode.vue';

const props = defineProps(nodeProps<BoxComponent>());

/*
 * 枠線は、子の上に重ねた SVG の四角形で描く。
 * 要素の枠線（border）にすると子の位置が線の太さだけずれ、印刷では太さも丸められるため。
 * box の幅は決まっていないことがある（stack の中で幅を省略）ので、四角形の大きさは CSS の calc で決める。
 */
const strokeMm = computed(() => props.node.strokeWidthMm ?? DEFAULTS.lineMm);
const strokeRectStyle = computed(() => ({
  x: mm(strokeMm.value / 2),
  y: mm(strokeMm.value / 2),
  width: `calc(100% - ${mm(strokeMm.value)})`,
  height: `calc(100% - ${mm(strokeMm.value)})`,
}));
</script>

<template>
  <div
    class="pl-box"
    :style="[placementStyle(node, placement), { backgroundColor: node.fill }]"
    :data-pl-path="path"
  >
    <ComponentNode
      v-for="(child, index) in node.children"
      :key="index"
      :node="child"
      :path="`${path}/children/${index}`"
      placement="box"
    />
    <svg v-if="node.stroke !== undefined" class="pl-box__stroke" aria-hidden="true">
      <rect
        :style="strokeRectStyle"
        fill="none"
        :stroke="node.stroke"
        :stroke-width="mm(strokeMm)"
      />
    </svg>
  </div>
</template>
