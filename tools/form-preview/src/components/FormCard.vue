<script setup lang="ts">
import type { Issue } from '@paperloom/core';
import { PaperloomDocument, type AssetResolver } from '@paperloom/vue';
import { computed, ref, shallowRef, watch, type PropType } from 'vue';
import { dataOptionsOf, defaultDataKeyOf, findDataOption } from '../forms/data-options.js';
import {
  assetBaseOf,
  dataCandidatesOf,
  type DefinitionEntry,
  type FileIndex,
} from '../forms/file-index.js';
import { loadPreview, type LoadedPreview } from '../forms/load-preview.js';
import { measureDocument, type OverlayItem } from '../inspect/measure-sheet.js';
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

const emit = defineEmits<{ select: [selected: SelectedComponent]; close: [] }>();

const dataGroups = computed(() =>
  dataOptionsOf(dataCandidatesOf(props.entry.path, props.index), props.index.dataFiles),
);
const dataKey = ref(defaultDataKeyOf(dataGroups.value));
const loaded = shallowRef<LoadedPreview>();
const loadError = ref<string>();
let loadCount = 0;

async function load(): Promise<void> {
  const current = ++loadCount;
  const option = findDataOption(dataGroups.value, dataKey.value);
  try {
    const result = await loadPreview(
      props.source,
      props.entry.path,
      option?.choice ?? { kind: 'sample', style: 'label' },
    );
    if (current !== loadCount) return;
    loaded.value = result;
    loadError.value = undefined;
  } catch (error) {
    if (current !== loadCount) return;
    loaded.value = undefined;
    loadError.value = error instanceof Error ? error.message : String(error);
  }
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

const renderIssues = ref<Issue[]>([]);
const items = shallowRef<OverlayItem[]>([]);
const sheetCount = ref(0);
// 帳票の要素。描ける帳票定義を読み込むと現れ、誤りがあると消える（消えると null になる）。
const scaled = ref<HTMLElement | null>();
// 帳票の等倍の大きさ。拡大（transform）の影響を受けない大きさを測る。
const natural = useNaturalSize(scaled);
const overflowPaths = computed(
  () =>
    new Set(
      renderIssues.value
        .filter((issue) => issue.code === 'render.text_overflow')
        .map((issue) => issue.path),
    ),
);
const selectedPath = computed(() =>
  props.selected?.cardKey === props.entry.path ? props.selected.item.path : undefined,
);

/** 描画が終わったら、部品の位置と大きさを測る。 */
function onRendered(issues: Issue[]): void {
  renderIssues.value = issues;
  const root = scaled.value?.querySelector<HTMLElement>('.pl-document');
  const definition = loaded.value?.definition;
  if (root === undefined || root === null || definition === undefined) return;
  items.value = measureDocument(root, definition, props.zoom);
  sheetCount.value = root.querySelectorAll('.pl-sheet').length;
}

function select(item: OverlayItem): void {
  emit('select', {
    formTitle: props.entry.title,
    cardKey: props.entry.path,
    item,
    isOverflowing: overflowPaths.value.has(item.path),
  });
}

function selectPath(path: string): void {
  const item = items.value.find((candidate) => candidate.path === path);
  if (item !== undefined) select(item);
}

const summary = computed(() => {
  const definition = loaded.value?.definition;
  if (definition === undefined) return '';
  const { paper, pagination } = definition;
  return `${paper.widthMm}×${paper.heightMm}mm · ${pagination.mode} · ${loaded.value?.records.length ?? 0}件 · ${sheetCount.value}面`;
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
          <optgroup v-if="dataGroups.candidates.length > 0" label="この帳票のデータ">
            <option v-for="option in dataGroups.candidates" :key="option.key" :value="option.key">
              {{ option.label }}
            </option>
          </optgroup>
          <optgroup label="見本（inputs から作る）">
            <option v-for="option in dataGroups.samples" :key="option.key" :value="option.key">
              {{ option.label }}
            </option>
          </optgroup>
          <optgroup v-if="dataGroups.others.length > 0" label="ほかのデータ">
            <option v-for="option in dataGroups.others" :key="option.key" :value="option.key">
              {{ option.label }}
            </option>
          </optgroup>
        </select>
      </label>
      <span class="card__summary">{{ summary }}</span>
    </div>
    <p v-if="loadError" class="card__error">{{ loadError }}</p>
    <p v-if="loaded?.note" class="card__note">{{ loaded.note }}</p>
    <template v-if="loaded">
      <IssueList
        title="帳票定義の検証"
        :issues="loaded.definitionIssues"
        @select-path="selectPath"
      />
      <IssueList title="印字データの検証" :issues="loaded.dataIssues" @select-path="selectPath" />
    </template>
    <IssueList title="描画の診断" :issues="renderIssues" @select-path="selectPath" />
    <div
      v-if="loaded?.definition"
      class="card__sheet"
      :style="{ width: `${natural.width * zoom}px`, height: `${natural.height * zoom}px` }"
    >
      <div ref="scaled" class="card__scaled" :style="{ transform: `scale(${zoom})` }">
        <PaperloomDocument
          :definition="loaded.definition"
          :records="loaded.records"
          :resolve-asset="resolveAsset"
          @rendered="onRendered"
        />
        <SheetOverlay
          :items="items"
          :options="options"
          :overflow-paths="overflowPaths"
          :selected-path="selectedPath"
          :zoom="zoom"
          @select="select"
        />
      </div>
    </div>
    <details v-if="items.length > 0" class="card__components">
      <summary>部品の一覧（どこに・何を・何文字ぐらい）</summary>
      <ComponentTable
        :items="items"
        :overflow-paths="overflowPaths"
        :selected-path="selectedPath"
        @select="select"
      />
    </details>
  </article>
</template>
