<script setup lang="ts">
import { createPrintRecord, type Catalog, type PrintRecord } from '@paperloom/core';
import { PaperloomDocument, printDocument } from '@paperloom/vue';
import { computed, onMounted, ref, shallowRef, type PropType } from 'vue';
import { apiUrl } from '../api/http.js';
import type { ServerStatus } from '../api/types.js';
import IssueList from '../components/IssueList.vue';
import ServerPdfPane from '../components/ServerPdfPane.vue';
import SheetViewer from '../components/SheetViewer.vue';
import {
  assetResolverFor,
  directFilesFromUrl,
  FORMS_BASE_URL,
  loadCatalog,
  loadFiles,
  loadForm,
  selectionFromUrl,
  selectionOf,
  selectionToUrl,
  type LoadedForm,
  type Selection,
} from '../forms-source.js';
import { useLatestLoad } from '../use-latest-load.js';
import { labelSkipOf } from './label-skip.js';

/**
 * 帳票の見本。帳票の一覧（forms/catalog.json）の帳票を、版と試し刷りのデータを選んで画面に描き、
 * ブラウザで印刷するか、同じ帳票定義と印字データでサーバ（Java）が作った PDF と並べて見比べる。
 *
 * URL の definition・data・assets でファイルを直接指定すると、一覧を使わずにその帳票だけを描く
 * （描画の確認のコマンド scripts/render-check.mjs が使う）。
 */
const props = defineProps({
  server: { type: Object as PropType<ServerStatus>, default: undefined },
});

/** ラベルのような小さい用紙は、画面で見やすいように拡大して表示する（印刷には影響しない）。 */
const SMALL_PAPER_WIDTH_MM = 120;
const SMALL_PAPER_ZOOM = 2;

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
const printRecord = ref<PrintRecord>();
const showsJson = ref(false);
const resolveAsset = shallowRef(assetResolverFor(FORMS_BASE_URL));
/** ラベル用紙（labelSheet）の使用済みの面の数の、入力欄の値。URL の labelSkip でも渡せる。 */
const labelSkipInput = ref(Number(new URLSearchParams(location.search).get('labelSkip') ?? 0));

const definition = computed(() => loaded.value?.definition);
/** 描画とサーバの PDF に渡す、使用済みの面の数（0 以上の整数。label-skip.ts）。 */
const labelSkip = computed(() => labelSkipOf(labelSkipInput.value, definition.value));
const isLabelSheet = computed(() => definition.value?.pagination.mode === 'labelSheet');
/** ファイルを直接指定して開いたか（一覧を使わない。サーバの PDF は作れない）。 */
const isDirect = ref(false);
/** ブラウザの描画と、サーバの PDF を並べて見比べるか。 */
const compares = ref(new URLSearchParams(location.search).get('compare') === '1');
const canServerPdf = computed(() => props.server?.pdf === true && !isDirect.value);
/** 今の帳票・版・データで、サーバが作る PDF。 */
const serverPdfUrl = computed(() => {
  const current = selection.value;
  if (current === undefined || current.datasetId === undefined) return undefined;
  const params = new URLSearchParams({
    form: current.form.id,
    version: String(current.version),
    dataset: current.datasetId,
    labelSkip: String(labelSkip.value),
  });
  return apiUrl(`api/samples/pdf?${params.toString()}`);
});
const previewZoom = computed(() =>
  (definition.value?.paper.widthMm ?? Infinity) < SMALL_PAPER_WIDTH_MM ? SMALL_PAPER_ZOOM : 1,
);

async function select(next: Selection): Promise<void> {
  selection.value = next;
  printRecord.value = undefined;
  history.replaceState(null, '', selectionToUrl(next) + (compares.value ? '&compare=1' : ''));
  await sheet.load(() => loadForm(next));
}

function selectForm(formId: string): void {
  const form = catalog.value?.forms.find((entry) => entry.id === formId);
  if (form !== undefined) void select(selectionOf(form));
}

function selectVersion(version: number): void {
  if (selection.value !== undefined) {
    void select(selectionOf(selection.value.form, version, selection.value.datasetId));
  }
}

function selectDataset(datasetId: string): void {
  if (selection.value !== undefined) {
    void select(selectionOf(selection.value.form, selection.value.version, datasetId));
  }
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
  const record = await createPrintRecord(target.definition, target.records);
  // 記録を作っているあいだに別の帳票を選んでいたら、選んでいない帳票を印刷しないように止める。
  if (loaded.value !== target || !canPrint.value) return;
  printRecord.value = record;
  await printDocument();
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
    catalogError.value = error instanceof Error ? error.message : String(error);
  }
});
</script>

<template>
  <div class="samples">
    <aside class="controls pl-screen-only">
      <p v-if="loadError" class="load-error" role="alert">{{ loadError }}</p>

      <template v-if="catalog && selection">
        <label>
          帳票
          <select
            :value="selection.form.id"
            @change="selectForm(($event.target as HTMLSelectElement).value)"
          >
            <option v-for="form in catalog.forms" :key="form.id" :value="form.id">
              {{ form.title }}
            </option>
          </select>
        </label>
        <label>
          版
          <select
            :value="selection.version"
            @change="selectVersion(Number(($event.target as HTMLSelectElement).value))"
          >
            <option
              v-for="entry in selection.form.versions"
              :key="entry.version"
              :value="entry.version"
            >
              第{{ entry.version }}版{{
                entry.version === selection.form.publishedVersion ? '（公開版）' : ''
              }}
              {{ entry.note ? `― ${entry.note}` : '' }}
            </option>
          </select>
        </label>
        <label v-if="selection.form.datasets">
          印字データ
          <select
            :value="selection.datasetId"
            @change="selectDataset(($event.target as HTMLSelectElement).value)"
          >
            <option
              v-for="dataset in selection.form.datasets"
              :key="dataset.id"
              :value="dataset.id"
            >
              {{ dataset.name }}
            </option>
          </select>
        </label>
      </template>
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
          v-if="!isDirect"
          class="button"
          :class="{ 'button--disabled': !canServerPdf || !serverPdfUrl }"
          :href="canServerPdf ? serverPdfUrl : undefined"
          :title="canServerPdf ? 'サーバ（Java）が同じ帳票定義で PDF を作る' : server?.message"
          target="_blank"
          rel="noopener"
          >サーバで PDF</a
        >
        <label v-if="!isDirect" class="toggle">
          <input v-model="compares" type="checkbox" :disabled="!canServerPdf" />
          並べて見比べる（左：ブラウザ、右：サーバの PDF）
        </label>
      </div>

      <IssueList title="帳票定義の検証" :issues="loaded?.definitionIssues ?? []" />
      <IssueList title="印字データの検証" :issues="loaded?.dataIssues ?? []" />
      <IssueList title="描画の診断" :issues="renderIssues" />

      <section v-if="printRecord" class="print-record">
        <h3>発行の記録（例）</h3>
        <pre>{{ JSON.stringify(printRecord, null, 2) }}</pre>
      </section>

      <button v-if="definition" type="button" class="secondary" @click="showsJson = !showsJson">
        {{ showsJson ? '帳票定義を閉じる' : '帳票定義（JSON）を見る' }}
      </button>
      <pre v-if="showsJson && definition" class="json-view">{{
        JSON.stringify(definition, null, 2)
      }}</pre>
    </aside>

    <section class="preview" :class="{ 'preview--compare': compares && canServerPdf }">
      <div class="preview__browser">
        <p v-if="compares && canServerPdf" class="preview__label pl-screen-only">
          ブラウザ（@paperloom/vue）
        </p>
        <!-- 並べて見比べるときは、列の幅に合わせて縮める（画面だけ。印刷は原寸）。
             rendered には関数をそのまま渡す。描いた帳票の読み込みの番号を閉じ込めた関数なので、
             前の帳票の描画の完了を、新しい帳票の完了と取り違えない（use-latest-load.ts）。 -->
        <SheetViewer
          v-if="definition && loaded && compares && canServerPdf"
          class="preview__fit"
          :definition="definition"
          :records="loaded.records"
          :resolve-asset="resolveAsset"
          :label-skip="labelSkip"
          :gutter="0"
          fit="width"
          @rendered="onRendered"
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
      <div v-if="compares && canServerPdf && serverPdfUrl" class="preview__server pl-screen-only">
        <p class="preview__label">サーバ（Java・PDFBox）</p>
        <ServerPdfPane :url="serverPdfUrl" />
      </div>
    </section>
  </div>
</template>
