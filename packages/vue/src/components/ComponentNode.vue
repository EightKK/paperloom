<script setup lang="ts">
import { evaluateCondition, type Component, type ComponentType } from '@paperloom/core';
import { computed, type Component as VueComponent } from 'vue';
import { nodeProps, useRenderContext } from '../injection.js';
import { keepsTogetherInFlow } from '../layout/flow-break.js';
import { placementStyle, rotatedContentStyle, rotationOf } from '../layout/placement-style.js';
import BarcodeNode from './nodes/BarcodeNode.vue';
import BoxNode from './nodes/BoxNode.vue';
import FixedTableNode from './nodes/FixedTableNode.vue';
import ImageNode from './nodes/ImageNode.vue';
import LineNode from './nodes/LineNode.vue';
import RectNode from './nodes/RectNode.vue';
import RowNode from './nodes/RowNode.vue';
import RuleNode from './nodes/RuleNode.vue';
import SpacerNode from './nodes/SpacerNode.vue';
import StackNode from './nodes/StackNode.vue';
import TableNode from './nodes/TableNode.vue';
import TextNode from './nodes/TextNode.vue';

const props = defineProps(nodeProps<Component>());
const context = useRenderContext();

// 表示する条件（when）を満たさない部品は描かない。stack・row の中では場所も詰まる。
const isVisible = computed(
  () => props.node.when === undefined || evaluateCondition(props.node.when, context.scope),
);
// 回す部品（rotateDeg）は、用紙の上の枠を外側に置き、その中で中身を回して描く。
const rotation = computed(() => rotationOf(props.node));
// flow の帳票で途中で改ページしない部品に印を付ける（改ページの規則は paperloom.css）。回す部品は外側の枠に付ける。
const flowBreakClass = computed(() =>
  keepsTogetherInFlow(props.node, props.placement, props.path) ? 'pl-keep-together' : undefined,
);

/**
 * 部品の種類ごとの描画コンポーネント。
 * box・stack・row はこのコンポーネントを使って子を描くので、互いに読み込み合う。
 * 表を関数の中で作り、読み込みが終わった後（描画のとき）に参照する。
 */
function rendererOf(type: ComponentType): VueComponent {
  const renderers: Readonly<Record<ComponentType, VueComponent>> = {
    box: BoxNode,
    stack: StackNode,
    row: RowNode,
    text: TextNode,
    line: LineNode,
    rect: RectNode,
    rule: RuleNode,
    spacer: SpacerNode,
    image: ImageNode,
    barcode: BarcodeNode,
    table: TableNode,
    fixedTable: FixedTableNode,
  };
  return renderers[type];
}
</script>

<template>
  <div
    v-if="isVisible && rotation !== 0"
    class="pl-rotated"
    :class="flowBreakClass"
    :style="placementStyle(node, placement)"
  >
    <div class="pl-rotated__content" :style="rotatedContentStyle(node, rotation)">
      <component :is="rendererOf(node.type)" :node="node" :path="path" placement="page" />
    </div>
  </div>
  <component
    :is="rendererOf(node.type)"
    v-else-if="isVisible"
    :class="flowBreakClass"
    :node="node"
    :path="path"
    :placement="placement"
  />
</template>
