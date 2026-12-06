<script setup lang="ts">
import { ref, watch } from 'vue';
import ErrorPlaceholder from './ErrorPlaceholder.vue';

/**
 * 帳票定義が参照する画像（image 部品・下地）。場所が決まらないか読み込めなければ、診断の印
 * （render.asset_missing）を付けた代わりの表示にする。class・alt・style は img に付ける。
 */
defineOptions({ inheritAttrs: false });

const props = defineProps({
  /** 画像の URL。参照の形が正しくなく、解決できなかったときは undefined。 */
  src: { type: String, default: undefined },
  /** 読み込めなかったときの、診断のメッセージ。 */
  missingMessage: { type: String, required: true },
  /** 読み込めなかったときに、画面に出す文。 */
  missingLabel: { type: String, required: true },
});

const hasFailed = ref(false);
// 別の画像に変わったら、前の画像の失敗を持ち越さずに読み込み直す。
watch(
  () => props.src,
  () => (hasFailed.value = false),
);
</script>

<template>
  <img
    v-if="src !== undefined && !hasFailed"
    v-bind="$attrs"
    :src="src"
    @error="hasFailed = true"
  />
  <ErrorPlaceholder v-else code="render.asset_missing" :message="missingMessage">
    {{ missingLabel }}
  </ErrorPlaceholder>
</template>
