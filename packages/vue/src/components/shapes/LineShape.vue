<script setup lang="ts">
import { computed, type PropType } from 'vue';
import { mm } from '../../layout/css-units.js';
import {
  dashArrayOf,
  lineCapOf,
  lineSvgLayout,
  viewBoxOf,
  type LineSpec,
} from '../../layout/stroke.js';

/** 1本の線を、親の領域の中に SVG で描く（太さを正確に出すため。layout/stroke.ts を参照）。 */
const props = defineProps({
  line: { type: Object as PropType<LineSpec>, required: true },
});

const layout = computed(() => lineSvgLayout(props.line));
const style = computed(() => ({
  left: mm(layout.value.box.xMm),
  top: mm(layout.value.box.yMm),
  width: mm(layout.value.box.widthMm),
  height: mm(layout.value.box.heightMm),
}));
</script>

<template>
  <!--
    Chrome は SVG の領域の高さを 1/64px 単位に切り捨てる。縦横比を保つ既定のままだと、細く長い線では幅も一緒に縮み、
    線の両端が指定より短くなるので、縦と横を別々に合わせる。
  -->
  <svg
    class="pl-shape"
    :style="style"
    :viewBox="viewBoxOf(layout.box.widthMm, layout.box.heightMm)"
    preserveAspectRatio="none"
    aria-hidden="true"
  >
    <line
      :x1="layout.x1"
      :y1="layout.y1"
      :x2="layout.x2"
      :y2="layout.y2"
      :stroke="line.color"
      :stroke-width="line.thicknessMm"
      :stroke-dasharray="dashArrayOf(line.style, line.thicknessMm)"
      :stroke-linecap="lineCapOf(line.style)"
    />
  </svg>
</template>
