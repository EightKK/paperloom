<script setup lang="ts">
import type { Issue } from '@paperloom/core';
import { printDocument } from '@paperloom/vue';
import { computed, onBeforeUnmount, onMounted, ref, watch, type PropType } from 'vue';
import SheetViewer from '../components/SheetViewer.vue';
import type { Route } from './route.js';
import { evenStarts, useAutoPaging } from './use-auto-paging.js';
import { useClock } from './use-clock.js';
import { useDocument } from './use-document.js';
import { useShopfloor } from './use-shopfloor.js';

/**
 * モニタ表示。ラインの横の大きな画面に出し続ける想定。
 * - 実績が進むと、サーバからの知らせ（Server-Sent Events）を受けて描き直す。別の PC のモニタでも同じ。
 * - 帳票が画面より長ければ、一定の間隔でページを送り、最後まで来たら先頭へ戻る。
 * - 作業指示書で op=current なら、作業中の工程が変わったときに表示を切り替えて知らせる。
 * 上の帯は画面だけのもので、このタブから印刷しても帳票だけが出る。
 */
const props = defineProps({
  route: { type: Object as PropType<Route>, required: true },
});

const NOTICE_MS = 8000;
const UPDATE_FLASH_MS = 4000;
/** 幅に合わせて表示するときに、1回で送る量（画面の高さに対する割合）。 */
const SCREEN_STEP_RATIO = 0.85;

const shopfloor = useShopfloor();
const now = useClock();
const orderNo = ref(props.route.orderNo);
const doc = ref(props.route.doc);
const op = ref(props.route.op);
const revision = computed(() => shopfloor.state.value?.revision);
const sheet = useDocument(orderNo, doc, op, revision);
const order = computed(() =>
  shopfloor.state.value?.orders.find((entry) => entry.orderNo === orderNo.value),
);

const viewer = ref<InstanceType<typeof SheetViewer>>();
const scroller = computed(() => viewer.value?.scroller);
const isPaging = ref(props.route.interval > 0);
const intervalSec = computed(() => (isPaging.value ? props.route.interval : 0));
/**
 * 描画の完了の知らせ。ページ送りの計測と、印刷できるかの判断の両方に渡す。sheet.onRendered は描いた帳票の
 * 読み込みの番号を閉じ込めた関数なので、描画するたびに作り直したものをテンプレートにそのまま渡す。
 */
const onRendered = computed(() => {
  const markRendered = sheet.onRendered.value;
  return (issues: readonly Issue[]) => {
    markRendered(issues);
    paging.measure();
  };
});
// 1ページ全体を見せるときは、描いた用紙の位置で止める（用紙のあいだの余白の分もずれない）。
// 幅に合わせるときは、続きが分かるように少し重ねて、画面の高さの一定の割合ずつ送る。
const paging = useAutoPaging(scroller, intervalSec, (maxScroll) =>
  props.route.fit === 'page'
    ? (viewer.value?.sheetStarts() ?? [])
    : evenStarts((scroller.value?.clientHeight ?? 0) * SCREEN_STEP_RATIO, maxScroll),
);

const summary = computed(() => {
  const target = order.value;
  if (target === undefined) return undefined;
  return {
    item: `${target.itemCode}　${target.itemName}`,
    lot: `${target.lotNo}・${target.quantity} ${target.unit}`,
    progress: `${target.completed}／${target.total} 工程`,
    current:
      target.current === null ? '全工程 完了' : `${target.current.seq} ${target.current.name}`,
    isUrgent: target.priority === '特急',
  };
});

const updatedAt = computed(() =>
  (shopfloor.state.value?.updatedAt ?? '').replace(/^\d{4}-(\d{2})-(\d{2})T/, '$1/$2 '),
);
const clockText = computed(() =>
  now.value.toLocaleTimeString('ja-JP', { hour: '2-digit', minute: '2-digit', second: '2-digit' }),
);

/** 実績が更新されたことを、しばらく目立たせる。 */
const isFlashing = ref(false);
let flashTimer: ReturnType<typeof setTimeout> | undefined;
watch(revision, (next, previous) => {
  if (previous === undefined) return;
  isFlashing.value = true;
  clearTimeout(flashTimer);
  flashTimer = setTimeout(() => (isFlashing.value = false), UPDATE_FLASH_MS);
});

/** 作業中の工程が変わったら知らせ、先頭から見せ直す。 */
const notice = ref('');
let noticeTimer: ReturnType<typeof setTimeout> | undefined;
watch(
  () => sheet.operation.value?.seq,
  (seq, previous) => {
    if (props.route.op !== 'current' || seq === undefined || previous === undefined) return;
    notice.value = `工程が切り替わりました：${previous} → ${seq} ${sheet.operation.value?.name ?? ''}`;
    scroller.value?.scrollTo({ top: 0 });
    paging.restart();
    clearTimeout(noticeTimer);
    noticeTimer = setTimeout(() => (notice.value = ''), NOTICE_MS);
  },
);

function toggleFullscreen(): void {
  if (document.fullscreenElement === null) {
    void document.documentElement.requestFullscreen?.();
  } else {
    void document.exitFullscreen();
  }
}

/** キーボード：Space でページ送りの一時停止、→ で次のページ、F で全画面。 */
function onKey(event: KeyboardEvent): void {
  if (event.target instanceof HTMLInputElement) return;
  if (event.key === ' ') isPaging.value = !isPaging.value;
  else if (event.key === 'ArrowRight') paging.next();
  else if (event.key === 'f' || event.key === 'F') toggleFullscreen();
  else return;
  event.preventDefault();
}

onMounted(() => {
  window.addEventListener('keydown', onKey);
  shopfloor.connect();
  void shopfloor.refresh();
});
onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKey);
  clearTimeout(flashTimer);
  clearTimeout(noticeTimer);
});

watch(
  () => sheet.title.value,
  (value) => (document.title = `${value}｜${orderNo.value ?? ''}（モニタ）`),
  { immediate: true },
);
</script>

<template>
  <div class="monitor">
    <header class="monitor__bar pl-screen-only">
      <div class="monitor__title">
        <span class="monitor__doc">{{ sheet.title.value }}</span>
        <span class="monitor__order">
          {{ orderNo }}
          <span v-if="summary?.isUrgent" class="badge badge--urgent">特急</span>
        </span>
      </div>
      <dl v-if="summary" class="monitor__facts">
        <div>
          <dt>品目</dt>
          <dd>{{ summary.item }}</dd>
        </div>
        <div>
          <dt>ロット・数量</dt>
          <dd>{{ summary.lot }}</dd>
        </div>
        <div>
          <dt>進捗</dt>
          <dd>{{ summary.progress }}</dd>
        </div>
        <div>
          <dt>現在の工程</dt>
          <dd class="monitor__current">{{ summary.current }}</dd>
        </div>
      </dl>
      <div class="monitor__status">
        <span class="monitor__clock">{{ clockText }}</span>
        <span
          class="monitor__update"
          :class="{
            'monitor__update--flash': isFlashing,
            'monitor__update--offline': !shopfloor.connected.value,
          }"
          >{{ shopfloor.connected.value ? `実績 ${updatedAt}` : 'サーバ未接続' }}</span
        >
      </div>
      <div class="monitor__controls">
        <span class="monitor__page">{{ paging.page.value }}／{{ paging.pageCount.value }}</span>
        <button type="button" :aria-pressed="isPaging" @click="isPaging = !isPaging">
          {{ isPaging ? 'ページ送り中' : 'ページ送り停止' }}
        </button>
        <button type="button" @click="toggleFullscreen">全画面</button>
        <!-- 今の指定の帳票が届き、エラーがなく、描画が終わるまでは印刷しない（作例の画面と同じ）。 -->
        <button type="button" :disabled="!sheet.canPrint.value" @click="printDocument()">
          印刷
        </button>
      </div>
    </header>
    <p v-if="notice" class="monitor__notice pl-screen-only" role="status">{{ notice }}</p>
    <p v-if="sheet.error.value || shopfloor.error.value" class="monitor__missing" role="alert">
      {{ sheet.error.value || shopfloor.error.value }}
    </p>
    <SheetViewer
      v-if="sheet.definition.value && sheet.checked.value"
      ref="viewer"
      class="monitor__sheet"
      :definition="sheet.definition.value"
      :records="sheet.checked.value.records"
      :fit="route.fit"
      :gutter="12"
      @rendered="onRendered"
    />
  </div>
</template>
