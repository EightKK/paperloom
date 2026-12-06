<script setup lang="ts">
import type { PropType } from 'vue';
import type { PaneWidthControl } from '../use-pane-width.js';

/** 欄の境目。ドラッグか ←→ キーで欄の幅を変え、ダブルクリックで元の幅に戻す。 */
defineProps({
  pane: { type: Object as PropType<PaneWidthControl>, required: true },
  /** 読み上げで伝える、幅を変える欄の名前。 */
  label: { type: String, required: true },
});
</script>

<template>
  <div
    class="splitter"
    role="separator"
    aria-orientation="vertical"
    :aria-label="label"
    :aria-valuenow="pane.width.value"
    tabindex="0"
    title="ドラッグで幅を変える（ダブルクリックで元の幅に戻す）"
    @pointerdown="pane.startDrag"
    @keydown="pane.onKeydown"
    @dblclick="pane.reset"
  ></div>
</template>
