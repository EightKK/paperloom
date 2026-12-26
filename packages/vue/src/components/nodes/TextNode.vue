<script setup lang="ts">
import { DEFAULTS, type TextComponent } from '@paperloom/core';
import { computed, ref } from 'vue';
import { useShrinkToFit } from '../../composables/use-shrink-to-fit.js';
import { nodeProps, useRenderContext } from '../../injection.js';
import { placementStyle } from '../../layout/placement-style.js';
import { hasShrinkStrut, textBoxStyle, textContentStyle } from '../../layout/text-style.js';
import { textOf } from '../../values/component-text.js';
import CellsText from './CellsText.vue';

const props = defineProps(nodeProps<TextComponent>());
const context = useRenderContext();
const container = ref<HTMLElement>();
const content = ref<HTMLElement>();

const text = computed(() => textOf(props.node, context.scope, context.formats));
const fit = computed(() => props.node.fit ?? DEFAULTS.textFit);
const maxPt = computed(() => props.node.fontPt ?? DEFAULTS.fontPt);
const fontPt = useShrinkToFit({
  container,
  content,
  isEnabled: () => fit.value === 'shrink' || fit.value === 'wrapShrink',
  maxPt: () => maxPt.value,
  minPt: () => props.node.minFontPt ?? DEFAULTS.shrinkMinFontPt,
  text: () => text.value,
});
const hasStrut = computed(() => hasShrinkStrut(props.node));
// 高さの決まった枠と、高さを決めない shrink（1行のままなので、縮小の下限でも幅に収まらないと切れる）で、はみ出しを
// 確かめる。ほかの高さの決まらない枠は文字に合わせて伸びる。clip は切ることを選んでいるので確かめない。
const overflowCheck = computed(() => {
  if (fit.value === 'clip') return undefined;
  if (props.placement === 'box' || props.node.heightMm !== undefined) return 'overflow';
  return hasStrut.value ? 'overflow-width' : undefined;
});
</script>

<template>
  <CellsText v-if="node.cells" :node="node" :path="path" :placement="placement" :text="text" />
  <div
    v-else
    ref="container"
    class="pl-text"
    :class="[`pl-text--${fit}`, { 'pl-text--strut': hasStrut }]"
    :style="[placementStyle(node, placement), textBoxStyle(node)]"
    :data-pl-path="path"
    :data-pl-check="overflowCheck"
  >
    <span ref="content" class="pl-text__content" :style="textContentStyle(node, fontPt)">{{
      text
    }}</span>
    <!-- 縮める前の大きさの見えない文字。枠の高さを決める。診断は最初の子を文字として計るので、後ろに置く。 -->
    <span
      v-if="hasStrut"
      class="pl-text__strut"
      aria-hidden="true"
      :style="textContentStyle(node, maxPt)"
      >{{ text }}</span
    >
  </div>
</template>
