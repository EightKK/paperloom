<script setup lang="ts">
import { paginate, type FormData, type FormDefinition, type Issue } from '@paperloom/core';
import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  provide,
  ref,
  watch,
  watchEffect,
  type PropType,
} from 'vue';
import { collectDiagnostics } from '../diagnostics/collect-diagnostics.js';
import { findMissingFonts } from '../diagnostics/missing-fonts.js';
import { layoutInputsKey, type AssetResolver, type PrintOffset } from '../injection.js';
import { buildPageCss, DEFAULT_FONT_FAMILY } from '../print/page-css.js';
import { claimPageStyle } from '../print/page-style-element.js';
import { nextFrame, waitForAssets } from '../print/readiness.js';
import FormSheet from './FormSheet.vue';

/**
 * 帳票を描画する。帳票定義と印字データは、validateDefinition・validateRecords で検証したものを渡す。
 *
 * 描画が終わると、要素に data-pl-ready="true" が付き、rendered イベントで診断結果を通知する。
 * 印刷用の @page の CSS もこのコンポーネントが文書に設定する（同時に印刷できる帳票は1種類。
 * 複数表示しているときは最後に表示した帳票の @page を使い、外すと残った帳票の @page に戻す）。
 */
const props = defineProps({
  definition: { type: Object as PropType<FormDefinition>, required: true },
  records: { type: Array as PropType<readonly FormData[]>, required: true },
  /** 画像の相対パスをURLにする関数。省略すると画像は「画像なし」と表示する。 */
  resolveAsset: { type: Function as PropType<AssetResolver>, default: undefined },
  fontFamily: { type: String, default: DEFAULT_FONT_FAMILY },
  /** ラベル用紙（labelSheet）の1枚目で、使用済みの面の数。その面を飛ばして並べる。 */
  labelSkip: { type: Number, default: 0 },
  /**
   * 印刷するときだけ、内容をずらす距離（mm）。プリンタごとの印字位置のずれを補正する。
   * 正の値で右・下へずらす。下地（background）は動かさない。
   */
  printOffset: { type: Object as PropType<PrintOffset>, default: undefined },
});

const emit = defineEmits<{
  /** 描画が終わったとき。画面で分かった問題（文字のはみ出しなど）を渡す。 */
  rendered: [issues: Issue[]];
}>();

const root = ref<HTMLElement>();
const isReady = ref(false);
const pages = computed(() =>
  paginate(props.definition, props.records, { labelSkip: props.labelSkip }),
);
const assetResolver = computed<AssetResolver>(() => props.resolveAsset ?? (() => undefined));

const pageStyle = claimPageStyle();
watchEffect(() =>
  pageStyle.update(buildPageCss(props.definition, { fontFamily: props.fontFamily })),
);

/** 文字の並び（枠の大きさ・書体）に関わる描画の入力。変わったら文字の縮小を計り直す（useShrinkToFit）。 */
const layoutInputs = () => [props.definition, props.records, props.fontFamily, props.labelSkip];
provide(layoutInputsKey, layoutInputs);

let renderCount = 0;

onBeforeUnmount(() => {
  pageStyle.release();
  // 待っている描き直しを古いものにする。外した後は要素の参照が null になり、続けると例外になる。
  renderCount++;
});

/** フォント・画像・縮小の計算を待ってから、完了の印を付けて診断結果を通知する。 */
async function settle(): Promise<void> {
  const current = ++renderCount;
  isReady.value = false;
  await nextTick();
  // 外した後の要素の参照は null（undefined ではない）になる。
  const element = root.value;
  if (current !== renderCount || element == null) return;
  await waitForAssets(element);
  await nextFrame();
  // 待っているあいだに描き直しが始まっていたか、外されていたら、古い結果は捨てる。
  if (current !== renderCount) return;
  isReady.value = true;
  const fontFaces = element.ownerDocument.fonts ?? [];
  emit('rendered', [
    ...collectDiagnostics(element),
    ...findMissingFonts(props.definition, fontFaces),
  ]);
}

onMounted(settle);
// 書体（fontFamily）が変わると折り返しや縮小が変わるので、診断結果も通知し直す。
watch(() => [...layoutInputs(), props.resolveAsset], settle);
</script>

<template>
  <div
    ref="root"
    class="pl-document"
    :data-pl-ready="isReady ? 'true' : 'false'"
    :data-pl-form="definition.id"
    :data-pl-version="definition.version"
    :style="{
      '--pl-font-family': fontFamily,
      '--pl-print-offset-x': printOffset === undefined ? undefined : `${printOffset.xMm}mm`,
      '--pl-print-offset-y': printOffset === undefined ? undefined : `${printOffset.yMm}mm`,
    }"
  >
    <FormSheet
      v-for="page in pages"
      :key="page.key"
      :definition="definition"
      :page="page"
      :resolve-asset="assetResolver"
    />
  </div>
</template>
