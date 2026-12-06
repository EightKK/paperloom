<script setup lang="ts">
import {
  DEFAULTS,
  evaluateCondition,
  resolveFieldValue,
  type RenderScope,
  type Watermark,
} from '@paperloom/core';
import { computed, type PropType } from 'vue';
import { pt } from '../layout/css-units.js';
import { fontFamilyStyle } from '../layout/font-style.js';

/**
 * 透かし。本体（ラベル用紙では1面）の中央に、内容の上へ重ねて描く。
 * when を満たさないときと、値が空のときは描かない。
 */
const props = defineProps({
  watermark: { type: Object as PropType<Watermark>, required: true },
  scope: { type: Object as PropType<RenderScope>, required: true },
});

const text = computed(() => {
  const { watermark, scope } = props;
  if (watermark.when !== undefined && !evaluateCondition(watermark.when, scope)) {
    return '';
  }
  if (watermark.text !== undefined) {
    return watermark.text;
  }
  const value = watermark.field === undefined ? null : resolveFieldValue(watermark.field, scope);
  return value === null ? '' : String(value);
});

const textStyle = computed(() => {
  const { watermark } = props;
  return {
    fontFamily: fontFamilyStyle(watermark.font),
    fontSize: pt(watermark.fontPt ?? DEFAULTS.watermarkFontPt),
    fontWeight: (watermark.bold ?? DEFAULTS.watermarkBold) ? 700 : 400,
    color: watermark.color ?? DEFAULTS.watermarkColor,
    opacity: watermark.opacity ?? DEFAULTS.watermarkOpacity,
    // 帳票定義の角度は右上がりが正。CSS の rotate は時計回りが正なので符号を逆にする。
    transform: `rotate(${-(watermark.angleDeg ?? DEFAULTS.watermarkAngleDeg)}deg)`,
  };
});
</script>

<template>
  <div v-if="text !== ''" class="pl-watermark" aria-hidden="true">
    <span class="pl-watermark__text" :style="textStyle">{{ text }}</span>
  </div>
</template>
