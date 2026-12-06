<script setup lang="ts">
import {
  contentAreaOf,
  DEFAULTS,
  fontFamilyOf,
  type FormDefinition,
  type RenderLabel,
  type RenderPage,
} from '@paperloom/core';
import { computed, ref, watch, type CSSProperties, type PropType } from 'vue';
import type { AssetResolver } from '../injection.js';
import { mm } from '../layout/css-units.js';
import ScopedBody from './ScopedBody.vue';

/** 1ページ（flow の帳票では1件分の流し込み、labelSheet では用紙1枚）を描く。 */
const props = defineProps({
  definition: { type: Object as PropType<FormDefinition>, required: true },
  page: { type: Object as PropType<RenderPage>, required: true },
  resolveAsset: { type: Function as PropType<AssetResolver>, required: true },
});

const isPaged = computed(() => props.definition.pagination.mode !== 'flow');
const background = computed(() => {
  const spec = props.definition.background;
  if (spec === undefined) return undefined;
  return { ...spec, url: props.resolveAsset(spec.src) };
});
/** 下地の画像の読み込みに失敗したか。画像の部品（ImageNode）と同じく、失敗したら診断の印を付けた代わりの表示にする。 */
const hasBackgroundFailed = ref(false);
watch(
  () => background.value?.url,
  () => (hasBackgroundFailed.value = false),
);
const sheetStyle = computed(() => {
  const { paper } = props.definition;
  const area = contentAreaOf(props.definition);
  return {
    '--pl-paper-width': mm(paper.widthMm),
    '--pl-paper-height': mm(paper.heightMm),
    '--pl-paper-margin': mm(paper.marginMm),
    '--pl-content-width': mm(area.widthMm),
    '--pl-content-height': mm(area.heightMm),
    // 帳票全体の書体。省略したときは PaperloomDocument の fontFamily（アプリの既定）を使う。
    '--pl-font-family':
      props.definition.font === undefined ? undefined : fontFamilyOf(props.definition.font),
  };
});

/** ラベル用紙の1面の位置と大きさ。 */
function labelStyle(label: RenderLabel): CSSProperties {
  const { pagination } = props.definition;
  if (pagination.mode !== 'labelSheet') {
    return {};
  }
  return {
    left: mm(label.xMm),
    top: mm(label.yMm),
    width: mm(pagination.labelWidthMm),
    height: mm(pagination.labelHeightMm),
  };
}
</script>

<template>
  <section
    class="pl-sheet"
    :class="isPaged ? 'pl-sheet--paged' : 'pl-sheet--flow'"
    :style="sheetStyle"
  >
    <!-- 下地は用紙全体に敷く。print: false は画面での確認用で、印刷しない。 -->
    <div
      v-if="background !== undefined"
      class="pl-sheet__background"
      :class="{
        'pl-sheet__background--screen-only': !(background.print ?? DEFAULTS.backgroundPrint),
      }"
      :style="{ opacity: background.opacity }"
      data-pl-path="/background"
    >
      <img
        v-if="background.url !== undefined && !hasBackgroundFailed"
        :src="background.url"
        alt=""
        @error="hasBackgroundFailed = true"
      />
      <div
        v-else
        class="pl-placeholder"
        data-pl-error-code="render.asset_missing"
        :data-pl-error-message="`下地の画像「${background.src}」を読み込めません`"
      >
        下地の画像なし
      </div>
    </div>
    <div class="pl-sheet__content">
      <template v-if="page.labels">
        <div
          v-for="label in page.labels"
          :key="label.key"
          class="pl-label"
          :style="labelStyle(label)"
        >
          <ScopedBody :definition="definition" :scope="label.scope" :resolve-asset="resolveAsset" />
        </div>
      </template>
      <ScopedBody
        v-else
        :definition="definition"
        :scope="page.scope"
        :resolve-asset="resolveAsset"
      />
    </div>
  </section>
</template>
