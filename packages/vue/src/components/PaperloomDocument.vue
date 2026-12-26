<script setup lang="ts">
import {
  paginate,
  type FormData,
  type FormDefinition,
  type Issue,
  withComponentIds,
} from '@paperloom/core';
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
import { useDrawInputs } from '../composables/use-draw-inputs.js';
import { collectDiagnostics } from '../diagnostics/collect-diagnostics.js';
import { findMissingFonts } from '../diagnostics/missing-fonts.js';
import { inputsVersionKey, type AssetResolver, type PrintOffset } from '../injection.js';
import { isDisplayed, whenDisplayed } from '../print/display.js';
import { buildPageCss, DEFAULT_FONT_FAMILY } from '../print/page-css.js';
import { claimPageStyle } from '../print/page-style-element.js';
import { nextFrame, waitForAssets } from '../print/readiness.js';
import FormSheet from './FormSheet.vue';

/**
 * 帳票を描画する。帳票定義と印字データは、validateDefinition・validateRecords で検証したものを渡す。
 *
 * 描画が終わると、要素に data-pl-ready="true" が付き、rendered イベントで診断結果を通知する。
 * 印字データは、配列を差し替えても、reactive な配列の中身をその場で書き換えても
 * （records[0].values.x = ... や行の追加・削除）描き直す。どちらも data-pl-ready をいったん "false" にし、
 * ページ分け・合計と繰越・文字の縮小・診断をやり直して、変更ごとに1回 rendered を通知する。
 * rendered を受けた親の描き直しで参照だけが変わったときは、描き直さない（useDrawInputs）。
 * 隠れているあいだ（display: none の中など）は大きさを計れないので、表示されるまで完了にしない。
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

/**
 * 描画の入力（帳票定義・印字データ・書体・labelSkip・画像の解決）が変わった回数。下の watch が数える。
 * 印字データの中身をその場で書き換えたときは配列が同じなので、ページ分けと文字の縮小（useShrinkToFit）は
 * この回数で気づく。入力を深くたどるのは、その watch の1か所だけにする。
 */
const inputsVersion = ref(0);
provide(inputsVersionKey, () => inputsVersion.value);

const pages = computed(() => {
  // paginate は呼ぶたびに合計・繰越の累計（RunningTotals）を作り、行の配列ごとに覚える。
  // 行の値をその場で書き換えても配列は同じなので、作り直さないと古い合計・繰越を描き続ける。
  void inputsVersion.value;
  return paginate(props.definition, props.records, { labelSkip: props.labelSkip });
});
const { assetResolver, notify, isEchoOfNotification } = useDrawInputs(props);

const pageStyle = claimPageStyle();
const pageCss = computed(() => buildPageCss(props.definition, { fontFamily: props.fontFamily }));
watchEffect(() => pageStyle.update(pageCss.value));

let renderCount = 0;
/** 隠れている帳票が表示されるのを待つのをやめる関数。待っていなければ何もしない。 */
let stopWaiting = (): void => undefined;

onBeforeUnmount(() => {
  pageStyle.release();
  // 待っている描き直しを古いものにする。外した後は要素の参照が null になり、続けると例外になる。
  renderCount++;
  stopWaiting();
});

/** 入力が変わったものとして、ページ分け・文字の縮小からやり直す。 */
function redraw(): void {
  inputsVersion.value++;
  void settle();
}

/**
 * 隠れている（display: none のタブの中など）あいだは大きさを計れないので、描画の完了とせず、表示されたら
 * 文字の縮小からやり直す。隠れているなら true を返す。
 */
function waitIfHidden(element: HTMLElement): boolean {
  if (isDisplayed(element)) return false;
  stopWaiting();
  stopWaiting = whenDisplayed(element, redraw);
  return true;
}

/** フォント・画像・縮小の計算を待ってから、完了の印を付けて診断結果を通知する。 */
async function settle(): Promise<void> {
  const current = ++renderCount;
  isReady.value = false;
  await nextTick();
  // 外した後の要素の参照は null（undefined ではない）になる。
  const element = root.value;
  if (current !== renderCount || element == null) return;
  if (waitIfHidden(element)) return;
  await waitForAssets(element);
  await nextFrame();
  // 待っているあいだに描き直しが始まっていたか、外されていたら、古い結果は捨てる。
  if (current !== renderCount || waitIfHidden(element)) return;
  isReady.value = true;
  const fontFaces = element.ownerDocument.fonts ?? [];
  const issues = withComponentIds(
    [...collectDiagnostics(element), ...findMissingFonts(props.definition, fontFaces)],
    props.definition,
  );
  await notify(() => emit('rendered', issues));
}

onMounted(settle);
// 補正は用紙上の位置だけを変える。親が毎回新しいオブジェクトを渡しても、同値なら再診断しない。
const offsetX = computed(() => props.printOffset?.xMm ?? 0);
const offsetY = computed(() => props.printOffset?.yMm ?? 0);
watch([offsetX, offsetY], settle);
// 入力が変わったら、描き直して診断結果を通知し直す（書体が変わると折り返しや縮小も変わる）。
// deep：reactive な印字データの中身をその場で書き換えたときも気づくため。印字データは values と一覧の行の
// 浅い形なので、段数を限らずにたどっても、変更ごとに印字データの量に比例する1回だけで済む。
// 補正以外の入力を1つの watch で見張るのは、いくつ同時に変わっても描き直しと通知を1回にするため
// （書体や画像の解決だけが変わったときもページを作り直すが、どちらもめったに変わらない）。
watch(
  () => [props.definition, props.records, props.fontFamily, props.labelSkip, props.resolveAsset],
  () => {
    if (isEchoOfNotification()) return;
    redraw();
  },
  { deep: true },
);
</script>

<template>
  <div
    ref="root"
    class="pl-document"
    :data-pl-ready="isReady ? 'true' : 'false'"
    :data-pl-generation="`${inputsVersion}/${offsetX}/${offsetY}`"
    :data-pl-page-css="pageCss"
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
