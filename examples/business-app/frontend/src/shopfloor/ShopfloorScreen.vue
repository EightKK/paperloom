<script setup lang="ts">
import { printDocument } from '@paperloom/vue';
import { computed, onMounted, ref, watch, type PropType } from 'vue';
import type { ServerStatus } from '../api/types.js';
import type { FitMode } from '../components/fit-mode.js';
import IssueSummary from '../components/IssueSummary.vue';
import SheetViewer from '../components/SheetViewer.vue';
import OrderList from './OrderList.vue';
import { updatedAtText } from './order-text.js';
import { documentPdfPath, OPEN_TRAVELERS_PDF_PATH, workPackPdfPath } from './pdf-paths.js';
import { routeToSearch, type DocumentKind, type OperationChoice, type Route } from './route.js';
import { useDocument } from './use-document.js';
import { shopfloorPdfUrl, useShopfloor } from './use-shopfloor.js';

/**
 * 製造現場の操作画面。製造指図を選び、工程管理票と作業指示書を見て、ブラウザで印刷するか、
 * サーバで PDF にするか、別タブのモニタに出す。印字データはどれもサーバが作る。
 */
const props = defineProps({
  route: { type: Object as PropType<Route>, required: true },
  server: { type: Object as PropType<ServerStatus>, default: undefined },
});

const DOCUMENTS: readonly { readonly kind: DocumentKind; readonly title: string }[] = [
  { kind: 'traveler', title: '工程管理票' },
  { kind: 'instruction', title: '作業指示書' },
];

const shopfloor = useShopfloor();
const orderNo = ref(props.route.orderNo);
const doc = ref<DocumentKind>(props.route.doc);
const op = ref<OperationChoice>(props.route.op);
const fit = ref<FitMode>('width');

const revision = computed(() => shopfloor.state.value?.revision);
const order = computed(() =>
  shopfloor.state.value?.orders.find((entry) => entry.orderNo === orderNo.value),
);
const sheet = useDocument(orderNo, doc, op, revision);
const issues = computed(() => [...sheet.issues.value, ...sheet.renderIssues.value]);
const updatedAt = computed(() =>
  updatedAtText(shopfloor.state.value?.updatedAt, { withYear: true }),
);
const canPdf = computed(() => props.server?.pdf === true);
const pdfTitle = computed(() => (canPdf.value ? undefined : props.server?.message));

/** 今見ている帳票の、サーバで作る PDF。 */
const documentPdfUrl = computed(() =>
  shopfloorPdfUrl(documentPdfPath(orderNo.value ?? '', doc.value, op.value)),
);
/** 今の製造指図の作業パック（工程管理票と全工程の作業指示書を1つにした PDF）。 */
const workPackPdfUrl = computed(() => shopfloorPdfUrl(workPackPdfPath(orderNo.value ?? '')));

function currentRoute(view: Route['view']): Route {
  return { ...props.route, view, orderNo: orderNo.value, doc: doc.value, op: op.value };
}

watch([orderNo, doc, op], () =>
  history.replaceState(null, '', routeToSearch(currentRoute('console'))),
);

// 指図を指定していなければ、最初の指図を選ぶ。
watch(
  () => shopfloor.state.value?.orders,
  (orders) => {
    if (orderNo.value === undefined || order.value === undefined) {
      orderNo.value = orders?.[0]?.orderNo;
    }
  },
);

/** 別タブでモニタ表示を開く。開いたタブは、実績が進むと自動で描き直す。 */
function openMonitor(): void {
  window.open(routeToSearch(currentRoute('monitor')), '_blank', 'noopener');
}

function openPdf(url: string): void {
  window.open(url, '_blank', 'noopener');
}

onMounted(() => {
  shopfloor.connect();
  void shopfloor.refresh();
});
</script>

<template>
  <div class="shopfloor">
    <div class="simulator pl-screen-only" aria-label="実績の模擬">
      <span class="simulator__clock">製造実行システム（模擬） 最終更新 {{ updatedAt }}</span>
      <span
        class="connection"
        :class="{ 'connection--on': shopfloor.connected.value }"
        :title="
          shopfloor.connected.value
            ? 'サーバから実績の更新を受け取っています'
            : 'サーバからの更新を受け取れていません'
        "
        >{{ shopfloor.connected.value ? '更新の配信：接続中' : '更新の配信：未接続' }}</span
      >
      <span class="toolbar__spacer"></span>
      <button
        type="button"
        :disabled="orderNo === undefined"
        @click="orderNo && shopfloor.advance(orderNo)"
      >
        この指図の実績を進める（+20分）
      </button>
      <label class="toggle">
        <input
          type="checkbox"
          :checked="shopfloor.state.value?.simulating ?? false"
          @change="shopfloor.simulate(($event.target as HTMLInputElement).checked)"
        />
        生産中の指図を自動で進める
      </label>
      <button type="button" class="button--quiet" @click="shopfloor.reset()">初期状態に戻す</button>
    </div>

    <aside class="shopfloor__orders pl-screen-only">
      <h2>製造指図</h2>
      <p v-if="shopfloor.error.value" class="load-error" role="alert">
        {{ shopfloor.error.value }}
      </p>
      <OrderList
        v-if="shopfloor.state.value"
        :orders="shopfloor.state.value.orders"
        :selected="orderNo"
        @select="orderNo = $event"
      />
      <button
        type="button"
        class="link-button"
        :disabled="!canPdf"
        :title="pdfTitle"
        @click="openPdf(shopfloorPdfUrl(OPEN_TRAVELERS_PDF_PATH))"
      >
        日次：未完了の指図の工程管理票（サーバ PDF）
      </button>
    </aside>

    <main class="shopfloor__main">
      <div class="toolbar pl-screen-only">
        <div class="tabs" role="tablist" aria-label="帳票">
          <button
            v-for="entry in DOCUMENTS"
            :key="entry.kind"
            type="button"
            role="tab"
            class="tab"
            :aria-selected="doc === entry.kind"
            @click="doc = entry.kind"
          >
            {{ entry.title }}
          </button>
        </div>
        <label v-if="doc === 'instruction'" class="field">
          工程
          <select v-model="op">
            <option value="current">作業中の工程に合わせる</option>
            <option v-for="entry in order?.routing ?? []" :key="entry.seq" :value="entry.seq">
              {{ entry.seq }}　{{ entry.name }}
            </option>
            <option value="all">全工程（まとめて印刷する用）</option>
          </select>
        </label>
        <label class="field">
          表示
          <select v-model="fit">
            <option value="width">幅に合わせる</option>
            <option value="page">1ページ全体</option>
          </select>
        </label>
        <IssueSummary :issues="issues" />
        <span class="toolbar__spacer"></span>
        <button type="button" @click="openMonitor">別タブでモニタ表示</button>
        <button
          type="button"
          :disabled="!canPdf"
          :title="pdfTitle"
          @click="openPdf(documentPdfUrl)"
        >
          サーバで PDF
        </button>
        <button
          type="button"
          :disabled="!canPdf || orderNo === undefined"
          :title="pdfTitle ?? '工程管理票と全工程の作業指示書を1つの PDF に'"
          @click="openPdf(workPackPdfUrl)"
        >
          作業パック（PDF）
        </button>
        <!-- 印刷できるのは、今選んでいる帳票が届き、エラーがなく、描画が終わってから。 -->
        <button
          type="button"
          class="button--primary"
          :disabled="!sheet.canPrint.value"
          @click="printDocument()"
        >
          ブラウザで印刷
        </button>
      </div>
      <p v-if="order" class="screen-title pl-screen-only">
        {{ order.orderNo }}　{{ sheet.title.value }}
      </p>
      <p v-if="sheet.error.value" class="load-error" role="alert">
        {{ sheet.error.value }}
      </p>
      <!-- rendered には関数をそのまま渡す。描いた帳票の読み込みの番号を閉じ込めた関数なので、
           前の帳票の描画の完了を、新しい帳票の完了と取り違えない（use-latest-load.ts）。 -->
      <SheetViewer
        v-if="sheet.definition.value && sheet.checked.value"
        class="shopfloor__sheet"
        :definition="sheet.definition.value"
        :records="sheet.checked.value.records"
        :fit="fit"
        @rendered="sheet.onRendered.value"
      />
    </main>
  </div>
</template>
