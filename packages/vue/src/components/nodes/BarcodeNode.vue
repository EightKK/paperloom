<script setup lang="ts">
import {
  DEFAULTS,
  isTwoDimensional,
  renderBarcode,
  supportsHumanReadableText,
  type BarcodeComponent,
} from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps, useRenderContext } from '../../injection.js';
import { barcodeModuleBox } from '../../layout/barcode-module.js';
import { mm, pt } from '../../layout/css-units.js';
import { placementStyle } from '../../layout/placement-style.js';
import { barcodeValueOf } from '../../values/component-text.js';
import ErrorPlaceholder from '../ErrorPlaceholder.vue';

const props = defineProps(nodeProps<BarcodeComponent>());
const context = useRenderContext();

const value = computed(() => barcodeValueOf(props.node, context.scope));
const result = computed(() =>
  renderBarcode({
    symbology: props.node.symbology,
    value: value.value,
    errorCorrection: props.node.errorCorrection,
    color: props.node.color,
  }),
);
const isSquare = computed(() => isTwoDimensional(props.node.symbology));
const moduleBox = computed(() => barcodeModuleBox(props.node, result.value));
/** moduleMm のときの大きさ。幅（2次元は高さも）を決め、枠の中央に置く。 */
const imageStyle = computed(() => {
  const box = moduleBox.value;
  if (box?.kind !== 'fit') return undefined;
  return box.heightMm === undefined
    ? { width: mm(box.widthMm), alignSelf: 'center' }
    : { width: mm(box.widthMm), height: mm(box.heightMm), flex: '0 0 auto', margin: 'auto' };
});
const problem = computed(() => {
  if (!result.value.ok) return result.value.message;
  return moduleBox.value?.kind === 'overflow' ? moduleBox.value.message : undefined;
});
const showsText = computed(
  () => props.node.showText === true && supportsHumanReadableText(props.node.symbology),
);
</script>

<template>
  <div class="pl-barcode" :style="placementStyle(node, placement)" :data-pl-path="path">
    <template v-if="result.ok && problem === undefined">
      <img
        class="pl-barcode__image"
        :class="{ 'pl-barcode__image--square': isSquare }"
        :src="result.dataUrl"
        :alt="value"
        :style="imageStyle"
      />
      <div
        v-if="showsText"
        class="pl-barcode__text"
        :style="{ fontSize: pt(node.textFontPt ?? DEFAULTS.barcodeTextFontPt) }"
      >
        {{ value }}
      </div>
    </template>
    <ErrorPlaceholder v-else code="render.barcode_invalid" :message="problem ?? ''">
      {{ problem }}
    </ErrorPlaceholder>
  </div>
</template>
