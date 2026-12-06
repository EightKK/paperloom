<script setup lang="ts">
import { bodyPlacement, type FormDefinition, type RenderScope } from '@paperloom/core';
import { provide, type PropType } from 'vue';
import { renderContextKey, type AssetResolver } from '../injection.js';
import { BODY_PATH } from '../layout/flow-break.js';
import ComponentNode from './ComponentNode.vue';
import WatermarkLayer from './WatermarkLayer.vue';

/**
 * 帳票の本体（body）を、1件分の値（scope）で描く。
 * 通常は1ページに1つ、ラベル用紙（labelSheet）ではラベル1枚ごとに1つ置く。
 */
const props = defineProps({
  definition: { type: Object as PropType<FormDefinition>, required: true },
  scope: { type: Object as PropType<RenderScope>, required: true },
  resolveAsset: { type: Function as PropType<AssetResolver>, required: true },
});

// getter で渡し、props が変わったときに部品が新しい値を読むようにする。
provide(renderContextKey, {
  get scope() {
    return props.scope;
  },
  get resolveAsset() {
    return props.resolveAsset;
  },
  get rowsPerPage() {
    const { pagination } = props.definition;
    return pagination.mode === 'fixedRows' ? pagination.rowsPerPage : 0;
  },
  get formats() {
    return props.definition.formats ?? {};
  },
  get texts() {
    return props.definition.texts ?? {};
  },
});
</script>

<template>
  <ComponentNode :node="definition.body" :path="BODY_PATH" :placement="bodyPlacement(definition)" />
  <WatermarkLayer
    v-if="definition.watermark !== undefined"
    :watermark="definition.watermark"
    :scope="scope"
  />
</template>
