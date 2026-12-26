<script setup lang="ts">
import { withPartSources, type Issue } from '@paperloom/core';
import { PaperloomDocument, type AssetResolver } from '@paperloom/vue';
import { computed, ref, shallowRef, watch, type PropType } from 'vue';
import {
  dataOptionsOf,
  defaultDataKeyOf,
  findDataOption,
  optgroupsOf,
} from '../forms/data-options.js';
import {
  assetBaseOf,
  dataCandidatesOf,
  type DefinitionEntry,
  type FileIndex,
} from '../forms/file-index.js';
import { formSummaryOf } from '../forms/form-summary.js';
import { loadPreview, type LoadedPreview } from '../forms/load-preview.js';
import { isSamePrintedPlace } from '../inspect/item-position.js';
import {
  measureDocument,
  type MeasuredDocument,
  type OverlayItem,
} from '../inspect/measure-sheet.js';
import { VUE_DOM } from '../inspect/vue-dom.js';
import { createLatestRunner } from '../latest-runner.js';
import type { OverlayOptions, SelectedComponent } from '../overlay-options.js';
import type { FileSource } from '../sources/file-source.js';
import { joinPath } from '../sources/relative-path.js';
import { useNaturalSize } from '../use-natural-size.js';
import ComponentTable from './ComponentTable.vue';
import IssueList from './IssueList.vue';
import SheetOverlay from './SheetOverlay.vue';

/** 帳票定義1つ分のプレビュー。検証結果・描画結果・部品の枠と一覧を並べる。 */
const props = defineProps({
  source: { type: Object as PropType<FileSource>, required: true },
  entry: { type: Object as PropType<DefinitionEntry>, required: true },
  index: { type: Object as PropType<FileIndex>, required: true },
  zoom: { type: Number, required: true },
  options: { type: Object as PropType<OverlayOptions>, required: true },
  /** ファイルが保存されるたびに増える。変わったら読み直す。 */
  revision: { type: Number, required: true },
  selected: { type: Object as PropType<SelectedComponent>, default: undefined },
});

const emit = defineEmits<{
  /** 部品を選んだとき。選んでいた部品が描き直しでなくなったら undefined。 */
  select: [selected: SelectedComponent | undefined];
  close: [];
}>();

/** 描いた帳票から分かったこと。描き直しか、描けない帳票定義になったときに、まとめて入れ替える。 */
interface Rendering extends MeasuredDocument {
  readonly issues: readonly Issue[];
}
const NOT_RENDERED: Rendering = { issues: [], items: [], sheets: [] };

const loaded = shallowRef<LoadedPreview>();
const dataCandidates = computed(() => dataCandidatesOf(props.entry.path, props.index));
const dataGroups = computed(() =>
  dataOptionsOf(dataCandidates.value, props.index.dataFiles, loaded.value?.cases),
);
const optgroups = computed(() => optgroupsOf(dataGroups.value));
/** 選んだ印字データ。選んでいなければ undefined。 */
const chosenDataKey = ref<string>();
/**
 * 描くのに使う印字データ。選んだファイルが置き場にないあいだは、既定のデータを使う。選んだ結果は残しておき、
 * 書きかけの保存で一時的に読めなくなったデータは、直したら選び直す。
 */
const dataKey = computed({
  get: () => {
    const chosen = chosenDataKey.value;
    const isKnown = chosen !== undefined && findDataOption(dataGroups.value, chosen) !== undefined;
    return isKnown ? chosen : defaultDataKeyOf(dataGroups.value);
  },
  set: (key) => (chosenDataKey.value = key),
});
const loadError = ref<string>();
const rendering = shallowRef(NOT_RENDERED);
// 印字データを選び直したり保存したりして続けて読み込むと、前の読み込みが後から終わることがある。
const runLatest = createLatestRunner();

async function load(): Promise<void> {
  const option = findDataOption(dataGroups.value, dataKey.value);
  const outcome = await runLatest(() =>
    loadPreview(
      props.source,
      props.entry.path,
      option?.choice ?? { kind: 'sample', style: 'label' },
      dataCandidates.value[0],
    ),
  );
  if (outcome.kind === 'superseded') return;
  loaded.value = outcome.kind === 'done' ? outcome.value : undefined;
  loadError.value = outcome.kind === 'failed' ? outcome.message : undefined;
  if (loaded.value?.definition === undefined) rendering.value = NOT_RENDERED;
}
watch([() => props.entry.path, dataKey, () => props.revision, () => props.source], load, {
  immediate: true,
});

const resolveAsset = computed<AssetResolver>(() => {
  const base = assetBaseOf(props.entry.path, props.index);
  return (reference) => {
    const path = joinPath(base, reference);
    return path === undefined ? undefined : props.source.assetUrl(path);
  };
});

// 帳票の要素。描ける帳票定義を読み込むと現れ、誤りがあると消える（消えると null になる）。
const scaled = ref<HTMLElement | null>();
// 帳票の等倍の大きさ。拡大（transform）の影響を受けない大きさを測る。
const natural = useNaturalSize(scaled);
const selectedItem = computed(() =>
  props.selected?.cardKey === props.entry.path ? props.selected.item : undefined,
);
/** 改ページの位置を画面で見せられない帳票か。 */
const isFlow = computed(() => loaded.value?.definition?.pagination.mode === 'flow');

/** 描画が終わったら、部品の位置と大きさを測る。 */
function onRendered(issues: Issue[]): void {
  const root = scaled.value?.querySelector<HTMLElement>(VUE_DOM.document);
  const preview = loaded.value;
  if (root === undefined || root === null || preview?.definition === undefined) return;
  const { definition, records, labelSkip } = preview;
  const measured = measureDocument(root, { definition, records, labelSkip }, props.zoom);
  if (measured === undefined) return;
  rendering.value = { issues: withPartSources(issues, preview), ...measured };
  reselect();
}

/** 選んでいる部品の詳しい情報を、描き直した結果に入れ替える。 */
function reselect(): void {
  if (selectedItem.value === undefined) return;
  const { key, path, position } = selectedItem.value;
  // 同じ部品はページ・部・行ごとにある。行が増えてページがずれたときは、同じ件・部・面・行のものを選び、
  // それもなければ（行が減ったときなど）、同じページのもの、最初のものの順に選ぶ。
  const candidates = rendering.value.items.filter((candidate) => candidate.path === path);
  const item =
    candidates.find((candidate) => candidate.key === key) ??
    candidates.find((candidate) => isSamePrintedPlace(candidate.position, position)) ??
    candidates.find((candidate) => candidate.position.sheetNumber === position.sheetNumber) ??
    candidates[0];
  if (item === undefined) emit('select', undefined);
  else select(item);
}

function select(item: OverlayItem): void {
  emit('select', {
    formTitle: props.entry.title,
    cardKey: props.entry.path,
    item,
    items: rendering.value.items,
    issues: rendering.value.issues,
    parts: loaded.value?.parts ?? [],
    overrides: loaded.value?.overrides ?? [],
  });
}

/** 検証結果の場所の部品を選ぶ。文字のはみ出しは表の場所で知らせるので、はみ出したセルがあればそれを選ぶ。 */
function selectPath(path: string): void {
  const candidates = rendering.value.items.filter(
    ({ summary }) => summary.path === path || summary.tablePath === path,
  );
  const item = candidates.find(({ overflowMm }) => overflowMm !== undefined) ?? candidates[0];
  if (item !== undefined) select(item);
}

const summary = computed(() => {
  const preview = loaded.value;
  if (preview?.definition === undefined) return '';
  return formSummaryOf(preview.definition, preview.records.length, rendering.value.sheets.length);
});
</script>

<template>
  <article class="card">
    <header class="card__header">
      <div class="card__heading">
        <h2 class="card__title">{{ entry.title }}</h2>
        <div class="card__meta">
          {{ entry.id
          }}<template v-if="entry.version !== undefined"> v{{ entry.version }}</template>
          <span v-if="entry.isVariant" class="badge">派生定義</span> · {{ entry.path }}
        </div>
      </div>
      <button type="button" class="icon-button" title="閉じる" @click="emit('close')">×</button>
    </header>
    <div class="card__toolbar">
      <label class="card__data">
        印字データ
        <select v-model="dataKey">
          <optgroup v-for="optgroup in optgroups" :key="optgroup.label" :label="optgroup.label">
            <option v-for="option in optgroup.options" :key="option.key" :value="option.key">
              {{ option.label }}
            </option>
          </optgroup>
        </select>
      </label>
      <span class="card__summary">{{ summary }}</span>
    </div>
    <p v-if="loadError" class="card__error">{{ loadError }}</p>
    <p v-if="loaded?.note" class="card__note">{{ loaded.note }}</p>
    <p v-if="loaded?.casesNote" class="card__info">{{ loaded.casesNote }}</p>
    <p v-if="isFlow" class="card__info">
      改ページの位置と理由は印刷のときに決まるため、この画面には表示しません。
    </p>
    <template v-if="loaded">
      <IssueList
        title="帳票定義の検証"
        :issues="loaded.definitionIssues"
        @select-path="selectPath"
      />
      <IssueList title="印字データの検証" :issues="loaded.dataIssues" @select-path="selectPath" />
    </template>
    <IssueList title="描画の診断" :issues="rendering.issues" @select-path="selectPath" />
    <div
      v-if="loaded?.definition"
      class="card__sheet"
      :style="{ width: `${natural.width * zoom}px`, height: `${natural.height * zoom}px` }"
    >
      <div ref="scaled" class="card__scaled" :style="{ transform: `scale(${zoom})` }">
        <PaperloomDocument
          :definition="loaded.definition"
          :records="loaded.records"
          :label-skip="loaded.labelSkip"
          :resolve-asset="resolveAsset"
          @rendered="onRendered"
        />
        <SheetOverlay
          :items="rendering.items"
          :sheets="rendering.sheets"
          :options="options"
          :selected="selectedItem"
          :zoom="zoom"
          @select="select"
        />
      </div>
    </div>
    <details v-if="rendering.items.length > 0" class="card__components">
      <summary>部品の一覧（どこに・何を・何文字ぐらい）</summary>
      <ComponentTable
        :items="rendering.items"
        :overrides="loaded?.overrides"
        :selected-path="selectedItem?.summary.tablePath ?? selectedItem?.path"
        @select="select"
      />
    </details>
  </article>
</template>
