<script setup lang="ts">
import { computed, onMounted, ref, watch, type PropType } from 'vue';
import type { ServerStatus } from '../api/types.js';
import type { FitMode } from '../components/fit-mode.js';
import SheetViewer from '../components/SheetViewer.vue';
import { usePrintDialog } from '../use-print-dialog.js';
import OrderList from './OrderList.vue';
import { updatedAtText } from './order-text.js';
import { documentPdfPath, OPEN_TRAVELERS_PDF_PATH, workPackPdfPath } from './pdf-paths.js';
import {
  operationForRouting,
  routeToSearch,
  type DocumentKind,
  type OperationChoice,
  type Route,
} from './route.js';
import ShopfloorSimulator from './ShopfloorSimulator.vue';
import ShopfloorToolbar from './ShopfloorToolbar.vue';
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
const { printError, openPrintDialog } = usePrintDialog();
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

/** 製造指図を選ぶ。工程も同時に決める（別々に変えると、間違った組で帳票を求めてしまう）。 */
function selectOrder(next: string | undefined): void {
  orderNo.value = next;
  op.value = operationForRouting(op.value, order.value?.routing ?? []);
}

// 指図を指定していないか、指定した指図がなければ、最初の指図を選ぶ。URL の工程番号も、ここで指図の工程に合わせる。
watch(
  () => shopfloor.state.value?.orders,
  (orders) => selectOrder(order.value?.orderNo ?? orders?.[0]?.orderNo),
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
    <ShopfloorSimulator
      :updated-at="updatedAt"
      :is-connected="shopfloor.connected.value"
      :is-simulating="shopfloor.state.value?.simulating ?? false"
      :can-advance="orderNo !== undefined"
      @advance="orderNo && shopfloor.advance(orderNo)"
      @simulate="shopfloor.simulate($event)"
      @reset="shopfloor.reset()"
    />

    <aside class="shopfloor__orders pl-screen-only">
      <h2>製造指図</h2>
      <p v-if="shopfloor.error.value" class="load-error" role="alert">
        {{ shopfloor.error.value }}
      </p>
      <OrderList
        v-if="shopfloor.state.value"
        :orders="shopfloor.state.value.orders"
        :selected="orderNo"
        @select="selectOrder"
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
      <ShopfloorToolbar
        v-model:doc="doc"
        v-model:op="op"
        v-model:fit="fit"
        :routing="order?.routing ?? []"
        :issues="issues"
        :can-pdf="canPdf"
        :pdf-title="pdfTitle"
        :has-order="orderNo !== undefined"
        :can-print="sheet.canPrint.value"
        @open-monitor="openMonitor"
        @open-document-pdf="openPdf(documentPdfUrl)"
        @open-work-pack-pdf="openPdf(workPackPdfUrl)"
        @print="openPrintDialog()"
      />
      <p v-if="order" class="screen-title pl-screen-only">
        {{ order.orderNo }}　{{ sheet.title.value }}
      </p>
      <p v-if="printError" class="load-error pl-screen-only" role="alert">{{ printError }}</p>
      <p v-if="sheet.error.value" class="load-error pl-screen-only" role="alert">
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
