<script setup lang="ts">
import type { FormData, FormDefinition, Issue } from '@paperloom/core';
import { PaperloomDocument, type AssetResolver } from '@paperloom/vue';
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, type PropType } from 'vue';
import { resolveFormAsset } from '../forms-source.js';
import { fitZoom, resizedFrame, type FitMode, type FrameSize } from './fit-mode.js';

/**
 * 帳票を、表示する枠の大きさに合わせて拡大・縮小して描く。拡大・縮小は画面だけで、印刷は原寸。
 * fit が page なら用紙1ページ全体が枠に入る大きさ、width なら枠の幅いっぱいにする。
 */
const props = defineProps({
  definition: { type: Object as PropType<FormDefinition>, required: true },
  records: { type: Array as PropType<readonly FormData[]>, required: true },
  fit: { type: String as PropType<FitMode>, default: 'width' },
  /** 枠の内側の余白（px）。用紙はこの内側に収める。 */
  gutter: { type: Number, default: 16 },
  /** 帳票定義の画像の相対パスを URL にする関数。省略すると帳票の置き場（/forms/）から。 */
  resolveAsset: { type: Function as PropType<AssetResolver>, default: resolveFormAsset },
  /** ラベル用紙（labelSheet）の使用済みの面の数。 */
  labelSkip: { type: Number, default: 0 },
});

const emit = defineEmits<{ rendered: [issues: Issue[]] }>();

const scroller = ref<HTMLElement>();
const frame = shallowRef<FrameSize>({ width: 0, height: 0 });

const zoom = computed(() => fitZoom(frame.value, props.definition.paper, props.fit));

/**
 * 描いた各ページ（用紙）の上端の、1ページ目の上端からの距離（画面の px）。モニタのページ送りに使う。
 * 用紙のあいだの余白（@paperloom/vue の .pl-sheet の margin）と拡大・縮小は CSS で決まるので、
 * 用紙の高さから計算せずに、描いた結果を測る。
 */
function sheetStarts(): number[] {
  const sheets = [...(scroller.value?.querySelectorAll<HTMLElement>('.pl-sheet') ?? [])];
  const first = sheets[0]?.getBoundingClientRect().top;
  if (first === undefined) return [];
  return sheets.map((sheet) => sheet.getBoundingClientRect().top - first);
}

let observer: ResizeObserver | undefined;
onMounted(() => {
  observer = new ResizeObserver(([entry]) => {
    if (entry === undefined) return;
    // 1px 未満の変化は無視する（fit-mode.ts）。同じオブジェクトを入れても描き直さない。
    frame.value = resizedFrame(frame.value, {
      width: entry.contentRect.width,
      height: entry.contentRect.height,
    });
  });
  if (scroller.value !== undefined) observer.observe(scroller.value);
});
onBeforeUnmount(() => observer?.disconnect());

defineExpose({ scroller, sheetStarts });
</script>

<template>
  <div ref="scroller" class="sheet-viewer" :style="{ '--sheet-gutter': `${gutter}px` }">
    <div class="sheet-viewer__zoom" :style="{ '--sheet-zoom': zoom }">
      <PaperloomDocument
        :definition="definition"
        :records="records"
        :resolve-asset="resolveAsset"
        :label-skip="labelSkip"
        @rendered="emit('rendered', $event)"
      />
    </div>
  </div>
</template>
