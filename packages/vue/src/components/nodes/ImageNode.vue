<script setup lang="ts">
import { DEFAULTS, isAssetPath, resolveFieldValue, type ImageComponent } from '@paperloom/core';
import { computed, ref, watch } from 'vue';
import { nodeProps, useRenderContext } from '../../injection.js';
import { placementStyle } from '../../layout/placement-style.js';

const props = defineProps(nodeProps<ImageComponent>());
const context = useRenderContext();

/**
 * 描く画像のパス。field なら印字データの値（空なら描かない）。値の形は印字データの検証で確かめるが、
 * 検証を通さずに渡されても外の場所を読まないよう、解決する前にも形を確かめる。
 */
const imagePath = computed(() => {
  if (props.node.field === undefined) return props.node.src ?? '';
  const value = resolveFieldValue(props.node.field, context.scope);
  return typeof value === 'string' ? value : '';
});
const source = computed(() =>
  isAssetPath(imagePath.value) ? context.resolveAsset(imagePath.value) : undefined,
);
const hasFailed = ref(false);
watch(source, () => (hasFailed.value = false));
</script>

<template>
  <div class="pl-image" :style="placementStyle(node, placement)" :data-pl-path="path">
    <template v-if="imagePath === ''"></template>
    <img
      v-else-if="source !== undefined && !hasFailed"
      class="pl-image__content"
      :src="source"
      :alt="node.alt ?? ''"
      :style="{ objectFit: node.fit ?? DEFAULTS.imageFit }"
      @error="hasFailed = true"
    />
    <div
      v-else
      class="pl-placeholder"
      data-pl-error-code="render.asset_missing"
      :data-pl-error-message="`画像「${imagePath}」を読み込めません`"
    >
      画像なし
    </div>
  </div>
</template>
