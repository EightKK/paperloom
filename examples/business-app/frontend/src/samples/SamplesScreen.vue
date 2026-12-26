<script setup lang="ts">
import { NOTHING_RESOLVED, withPartSources, type Catalog } from '@paperloom/core';
import { computed, onMounted, ref, shallowRef, watch, type PropType } from 'vue';
import { apiUrl, messageOf } from '../api/http.js';
import type { ServerStatus } from '../api/types.js';
import IssueList from '../components/IssueList.vue';
import {
  directFilesFromUrl,
  selectionFromUrl,
  selectionToUrl,
  type Selection,
} from '../form-selection.js';
import {
  assetResolverFor,
  FORMS_BASE_URL,
  loadCatalog,
  loadFiles,
  loadForm,
  type LoadedForm,
} from '../forms-source.js';
import { IS_STATIC_SITE } from '../screen.js';
import { useLatestLoad } from '../use-latest-load.js';
import { usePrintDialog } from '../use-print-dialog.js';
import { labelSkipOf } from './label-skip.js';
import { tryCreatePrintRecord, type PrintRecordResult } from './print-record.js';
import SampleSelector from './SampleSelector.vue';
import SamplesPreview from './SamplesPreview.vue';
import { samplesPdfPath, samplesPrintPath } from './samples-view.js';
import { useDirectPrint } from './use-direct-print.js';

/**
 * 帳票の見本。帳票の一覧（samples/catalog.json）の帳票を、版と試し刷りのデータを選んで画面に描き、
 * ブラウザで印刷するか、同じ帳票定義と印字データでサーバ（Java）が作った PDF と並べて見比べる。
 * サーバにプリンタを設定していれば、サーバの PDF をそのプリンタへ直接送れる（use-direct-print.ts）。
 *
 * URL の definition・data・assets でファイルを直接指定すると、一覧を使わずにその帳票だけを描く
 * （描画の確認のコマンド scripts/check/render-check.mjs が使う）。
 */
const props = defineProps({
  server: { type: Object as PropType<ServerStatus>, default: undefined },
});

const catalog = shallowRef<Catalog>();
const selection = shallowRef<Selection>();
// 帳票を選び直したとき、前に選んだ帳票の応答があとから届いても使わない。印刷できるのは、
// 今選んでいる帳票が届き、エラーがなく、描画が終わってから（use-latest-load.ts）。
const sheet = useLatestLoad<LoadedForm>((loaded) => [
  ...loaded.definitionIssues,
  ...loaded.dataIssues,
]);
const { value: loaded, renderIssues, onRendered, canPrint, isLoading } = sheet;
const catalogError = ref('');
const loadError = computed(() => catalogError.value || sheet.error.value);
/** 直前の印刷の、発行の記録（例）。作れなかったときは、その理由。 */
const printRecord = shallowRef<PrintRecordResult>();
const { printError, openPrintDialog } = usePrintDialog();
const showsJson = ref(false);
const resolveAsset = shallowRef(assetResolverFor(FORMS_BASE_URL));
/** ラベル用紙（labelSheet）の使用済みの面の数の、入力欄の値。URL の labelSkip でも渡せる。 */
const labelSkipInput = ref(Number(new URLSearchParams(location.search).get('labelSkip') ?? 0));

const definition = computed(() => loaded.value?.definition);
/** 描画の診断。共通部品の中の問題には、直すファイルを添える。 */
const renderIssueList = computed(() =>
  withPartSources(renderIssues.value, loaded.value ?? NOTHING_RESOLVED),
);
/** 描画とサーバの PDF に渡す、使用済みの面の数（0 以上の整数。label-skip.ts）。 */
const labelSkip = computed(() => labelSkipOf(labelSkipInput.value, definition.value));
const isLabelSheet = computed(() => definition.value?.pagination.mode === 'labelSheet');
/** ファイルを直接指定して開いたか（一覧を使わない。サーバの PDF は作れない）。 */
const isDirect = ref(false);
/** サーバの PDF の操作（サーバで PDF・並べて見比べる）を出すか。公開用の見本ではサーバがないので出さない。 */
const showsServerActions = computed(() => !isDirect.value && !IS_STATIC_SITE);
/** ブラウザの描画と、サーバの PDF を並べて見比べるか。 */
const compares = ref(new URLSearchParams(location.search).get('compare') === '1');
const canServerPdf = computed(() => props.server?.pdf === true && !isDirect.value);
/** 今の帳票・版・データで、サーバが作る PDF。 */
const serverPdfUrl = computed(() => {
  const path = samplesPdfPath(selection.value, labelSkip.value);
  return path === undefined ? undefined : apiUrl(path);
});
/** ブラウザの描画と、サーバの PDF を今並べているか。 */
const isComparing = computed(() => compares.value && canServerPdf.value);
const direct = useDirectPrint();
const { printers, printer, isSending, outcome } = direct;
/** プリンタへ送る操作を出すか。サーバで PDF を作れて、プリンタが1台以上あるときだけ。 */
const canDirectPrint = computed(() => canServerPdf.value && printers.value.length > 0);

function sendToPrinter(): Promise<void> {
  const name = printer.value;
  // 選び直した帳票を読み込んでいるあいだは送らない。labelSkip は読み込んだ帳票から決めるので、
  // 前の帳票の値のまま新しい帳票を送ってしまうため。
  if (!canDirectPrint.value || isLoading.value || name === undefined) return Promise.resolve();
  // 応答を待つあいだに選び直されても結果が取り違えられないよう、押した時点の選択を名前にして渡す。
  return direct.send(
    samplesPrintPath(selection.value, labelSkip.value, name),
    subjectOf(selection.value),
  );
}

/** 送る帳票を表す文。選択欄の表示（帳票名・第N版・印字データ名）と同じ呼び方にする。 */
function subjectOf(current: Selection | undefined): string {
  if (current === undefined) return '';
  const dataset = current.form.datasets?.find((entry) => entry.id === current.datasetId);
  return [current.form.title, `第${current.version}版`, dataset?.name].filter(Boolean).join(' ');
}

// サーバに繋がったと分かってからプリンタの一覧を読む。サーバがないときは要求も送らない。
watch(
  () => props.server,
  (server) => {
    if (server !== undefined) void direct.load();
  },
  { immediate: true },
);

async function select(next: Selection): Promise<void> {
  selection.value = next;
  printRecord.value = undefined;
  printError.value = '';
  direct.clear();
  history.replaceState(null, '', selectionToUrl(next) + (compares.value ? '&compare=1' : ''));
  const current = catalog.value;
  if (current === undefined) return;
  await sheet.load(() => loadForm(next, current));
}

function inputLabelSkip(event: Event): void {
  labelSkipInput.value = Number((event.target as HTMLInputElement).value);
}

/** 入力を終えたら、入力欄の表示も使う値（負の数や小数を直したもの）にそろえる。 */
function settleLabelSkip(event: Event): void {
  labelSkipInput.value = labelSkip.value;
  (event.target as HTMLInputElement).value = String(labelSkip.value);
}

async function print(): Promise<void> {
  const target = loaded.value;
  if (!canPrint.value || target?.definition === undefined) return;
  // 発行の記録は、印刷画面を開く前に作る。保存先への書き込みは業務アプリの役割。
  const record = await tryCreatePrintRecord(target.definition, target.records);
  // 記録を作っているあいだに別の帳票を選んでいたら、選んでいない帳票を印刷しないように止める。
  if (loaded.value !== target || !canPrint.value) return;
  printRecord.value = record;
  await openPrintDialog();
}

onMounted(async () => {
  const params = new URLSearchParams(location.search);
  const direct = directFilesFromUrl(params);
  try {
    if (direct !== undefined) {
      // ファイルを直接指定したときは、カタログを使わずにそのファイルだけを描く。
      isDirect.value = true;
      resolveAsset.value = assetResolverFor(direct.assetBase);
      await sheet.load(() => loadFiles(direct.definition, direct.data));
      return;
    }
    catalog.value = await loadCatalog();
    await select(selectionFromUrl(catalog.value, params));
  } catch (error) {
    catalogError.value = messageOf(error);
  }
});
</script>

<template>
  <div class="samples">
    <aside class="controls pl-screen-only">
      <p v-if="loadError" class="load-error" role="alert">{{ loadError }}</p>
      <p v-if="printError" class="load-error" role="alert">{{ printError }}</p>

      <SampleSelector
        v-if="catalog && selection"
        :catalog="catalog"
        :selection="selection"
        @select="select"
      />
      <label v-if="isLabelSheet">
        使用済みの面の数
        <input
          :value="labelSkip"
          type="number"
          min="0"
          step="1"
          class="number-input"
          @input="inputLabelSkip"
          @change="settleLabelSkip"
        />
      </label>

      <div class="actions">
        <button type="button" class="primary" :disabled="!canPrint" @click="print">
          ブラウザで印刷・PDF保存
        </button>
        <a
          v-if="showsServerActions"
          class="button"
          :class="{ 'button--disabled': !canServerPdf || !serverPdfUrl }"
          :href="canServerPdf ? serverPdfUrl : undefined"
          :title="canServerPdf ? 'サーバ（Java）が同じ帳票定義で PDF を作る' : server?.message"
          target="_blank"
          rel="noopener"
          >サーバで PDF</a
        >
        <!-- 結果を読み上げる場所（role）は、送る操作を出しているあいだずっと置いておき、中身だけを出し入れする。
             文の入った要素を後から作ったり role を切り替えたりすると、読み上げソフトが告げないことがあるため。 -->
        <div v-if="canDirectPrint" class="direct-print-area">
          <div class="direct-print">
            <select v-model="printer" aria-label="送り先のプリンタ">
              <option v-for="entry in printers" :key="entry.name" :value="entry.name">
                {{ entry.name }}（{{ entry.protocol }}）
              </option>
            </select>
            <button
              type="button"
              :disabled="isSending || isLoading || !serverPdfUrl"
              title="サーバで PDF を作り、選んだプリンタへ直接送る（印刷ダイアログを出さない）"
              @click="sendToPrinter"
            >
              {{ isSending ? '送っています…' : 'プリンタへ送る' }}
            </button>
          </div>
          <div role="status" aria-live="polite">
            <div v-if="outcome && !outcome.isError" class="direct-print__outcome">
              <p class="direct-print__message">{{ outcome.message }}</p>
              <p v-for="warning in outcome.warnings" :key="warning" class="direct-print__warning">
                {{ warning }}
              </p>
            </div>
          </div>
          <div role="alert">
            <div v-if="outcome?.isError" class="direct-print__outcome direct-print__outcome--error">
              <p class="direct-print__message">{{ outcome.message }}</p>
              <p v-for="warning in outcome.warnings" :key="warning" class="direct-print__warning">
                {{ warning }}
              </p>
            </div>
          </div>
        </div>
        <label v-if="showsServerActions" class="toggle">
          <input v-model="compares" type="checkbox" :disabled="!canServerPdf" />
          並べて見比べる（左：ブラウザ、右：サーバの PDF）
        </label>
      </div>

      <IssueList title="帳票定義の検証" :issues="loaded?.definitionIssues ?? []" />
      <IssueList title="印字データの検証" :issues="loaded?.dataIssues ?? []" />
      <IssueList title="描画の診断" :issues="renderIssueList" />

      <section v-if="printRecord" class="print-record">
        <h3>発行の記録（例）</h3>
        <p v-if="printRecord.error" class="load-error">{{ printRecord.error }}</p>
        <pre v-else>{{ JSON.stringify(printRecord.record, null, 2) }}</pre>
      </section>

      <button v-if="definition" type="button" class="secondary" @click="showsJson = !showsJson">
        {{ showsJson ? '帳票定義を閉じる' : '帳票定義（JSON）を見る' }}
      </button>
      <pre v-if="showsJson && definition" class="json-view">{{
        JSON.stringify(definition, null, 2)
      }}</pre>
    </aside>

    <!-- rendered には関数をそのまま渡す。描いた帳票の読み込みの番号を閉じ込めた関数なので、
         前の帳票の描画の完了を、新しい帳票の完了と取り違えない（use-latest-load.ts）。 -->
    <SamplesPreview
      :loaded="loaded"
      :is-loading="isLoading"
      :resolve-asset="resolveAsset"
      :label-skip="labelSkip"
      :is-comparing="isComparing"
      :server-pdf-url="serverPdfUrl"
      @rendered="onRendered"
    />
  </div>
</template>
