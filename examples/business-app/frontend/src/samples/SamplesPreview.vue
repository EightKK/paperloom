<script setup lang="ts">
import type { Issue } from '@paperloom/core';
import { PaperloomDocument, type AssetResolver } from '@paperloom/vue';
import { computed, ref, useTemplateRef, type PropType } from 'vue';
import { previewZoomOf } from '../components/fit-mode.js';
import ServerPdfPane from '../components/ServerPdfPane.vue';
import SheetViewer from '../components/SheetViewer.vue';
import type { LoadedForm } from '../forms-source.js';
import { isTraceRequested, renderTraceJson } from './render-trace.js';

/**
 * 帳票の見本の描画欄。読み込んだ帳票をブラウザで描き、見比べるときはサーバ（Java）の PDF を右に並べる。
 * 描画の完了（rendered）はそのまま渡す。受け取る関数は親が描画したときのものなので、読み込みの番号を閉じ込めた
 * 関数（use-latest-load.ts）の意味は変わらない。
 */
const props = defineProps({
  /** 表示する読み込みの結果。読み込み中と、読み込みに失敗したときは undefined。 */
  loaded: { type: Object as PropType<LoadedForm>, default: undefined },
  isLoading: { type: Boolean, required: true },
  resolveAsset: { type: Function as PropType<AssetResolver>, required: true },
  labelSkip: { type: Number, required: true },
  /** ブラウザの描画と、サーバの PDF を並べて見比べるか。 */
  isComparing: { type: Boolean, required: true },
  serverPdfUrl: { type: String, default: undefined },
});

const emit = defineEmits<{ rendered: [issues: Issue[]] }>();

const definition = computed(() => props.loaded?.definition);
const previewZoom = computed(() => previewZoomOf(definition.value?.paper.widthMm));

const previewElement = useTemplateRef('preview');
/** 描画の記録（JSON）。compare-renderers が URL に trace=1 を付けて開いたときだけ作る。 */
const trace = ref('');
// 帳票を選ぶと画面が URL を書き換え、この指定は消える。そのため、画面を開いたときの値を使う。
const tracesRendering = isTraceRequested(location.search);

function onRendered(issues: Issue[]): void {
  if (tracesRendering && previewElement.value && props.loaded) {
    trace.value = renderTraceJson(previewElement.value, props.loaded, props.labelSkip);
  }
  emit('rendered', issues);
}
</script>

<template>
  <section ref="preview" class="preview" :class="{ 'preview--compare': isComparing }">
    <div class="preview__browser">
      <p v-if="isComparing" class="preview__label pl-screen-only">ブラウザ（@paperloom/vue）</p>
      <!-- 並べて見比べるときは、列の幅に合わせて縮める（画面だけ。印刷は原寸）。 -->
      <SheetViewer
        v-if="definition && loaded && isComparing"
        class="preview__fit"
        :definition="definition"
        :records="loaded.records"
        :resolve-asset="resolveAsset"
        :label-skip="labelSkip"
        :gutter="0"
        fit="width"
        @rendered="emit('rendered', $event)"
      />
      <div
        v-else-if="definition && loaded"
        class="preview__zoom"
        :style="{ '--preview-zoom': previewZoom }"
      >
        <PaperloomDocument
          :definition="definition"
          :records="loaded.records"
          :resolve-asset="resolveAsset"
          :label-skip="labelSkip"
          @rendered="onRendered"
        />
      </div>
      <p v-else-if="isLoading" class="preview__empty pl-screen-only">読み込んでいます…</p>
      <p v-else-if="loaded" class="preview__empty pl-screen-only" data-load-state="invalid">
        帳票定義か印字データにエラーがあるため、表示できません。
      </p>
    </div>
    <div v-if="isComparing && serverPdfUrl" class="preview__server pl-screen-only">
      <p class="preview__label">サーバ（Java・PDFBox）</p>
      <ServerPdfPane :url="serverPdfUrl" />
    </div>
    <pre v-if="trace" class="render-trace pl-screen-only" hidden>{{ trace }}</pre>
  </section>
</template>
