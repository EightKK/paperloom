<script setup lang="ts">
import type { TextComponent } from '@paperloom/core';
import { computed, ref, type PropType } from 'vue';
import { useShrinkToFit } from '../../composables/use-shrink-to-fit.js';
import { mm, pt } from '../../layout/css-units.js';
import { horizontalAlignStyle } from '../../layout/text-style.js';

/** 固定行数の表の1つのセル。位置は表の左上からの mm で受け取る。 */
const props = defineProps({
  text: { type: String, required: true },
  xMm: { type: Number, required: true },
  yMm: { type: Number, required: true },
  widthMm: { type: Number, required: true },
  heightMm: { type: Number, required: true },
  fontPt: { type: Number, required: true },
  minFontPt: { type: Number, required: true },
  align: { type: String as PropType<NonNullable<TextComponent['align']>>, default: 'left' },
  fit: { type: String as PropType<'clip' | 'shrink' | 'wrapShrink'>, default: 'shrink' },
  bold: { type: Boolean, default: false },
  color: { type: String, default: undefined },
});

const container = ref<HTMLElement>();
const content = ref<HTMLElement>();
const fittedPt = useShrinkToFit({
  container,
  content,
  isEnabled: () => props.fit !== 'clip',
  maxPt: () => props.fontPt,
  minPt: () => props.minFontPt,
  text: () => props.text,
});

const boxStyle = computed(() => ({
  left: mm(props.xMm),
  top: mm(props.yMm),
  width: mm(props.widthMm),
  height: mm(props.heightMm),
  color: props.color,
}));
</script>

<template>
  <div
    ref="container"
    class="pl-cell"
    :class="{ 'pl-cell--wrap-shrink': fit === 'wrapShrink' }"
    :style="boxStyle"
    :data-pl-check="fit !== 'clip' ? 'overflow' : undefined"
  >
    <span
      ref="content"
      class="pl-cell__content"
      :style="{
        fontSize: pt(fittedPt),
        fontWeight: bold ? 700 : 400,
        ...horizontalAlignStyle(align),
      }"
      >{{ text }}</span
    >
  </div>
</template>
