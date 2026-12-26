<script setup lang="ts">
import { computed, ref, shallowRef } from 'vue';
import AppHeader from './components/AppHeader.vue';
import ComponentInspector from './components/ComponentInspector.vue';
import FileList from './components/FileList.vue';
import FormCard from './components/FormCard.vue';
import PaneSplitter from './components/PaneSplitter.vue';
import { selectedEntriesOf, toggleSelection } from './form-selection.js';
import type { OverlayItem } from './inspect/measure-sheet.js';
import {
  DEFAULT_OVERLAY_OPTIONS,
  type OverlayOptions,
  type SelectedComponent,
} from './overlay-options.js';
import { usePaneWidth } from './use-pane-width.js';
import { usePersistedRef } from './use-persisted-ref.js';
import { usePreviewSource } from './use-preview-source.js';
import { useSavedSelection } from './use-saved-selection.js';
import { parseSavedZoom } from './zoom.js';

/**
 * 帳票プレビューの画面。左に帳票定義の一覧、中央に選んだ帳票を並べ、右に選んだ部品の詳しい情報を出す。
 */
const { source, index, revision, isLoading, hasServer, error, connectServer, openFiles } =
  usePreviewSource();

const STORAGE_PREFIX = 'paperloom-preview';

const zoom = usePersistedRef(`${STORAGE_PREFIX}:zoom`, parseSavedZoom);
const options = shallowRef<OverlayOptions>(DEFAULT_OVERLAY_OPTIONS);
// 選んだ帳票は置き場ごとに覚えておき、開き直したときに同じ帳票を並べる。
const selectedPaths = useSavedSelection(
  () => `${STORAGE_PREFIX}:selected:${source.value?.name ?? ''}`,
  index,
);
const selected = shallowRef<SelectedComponent>();
const showsFiles = ref(true);
const showsInspector = ref(true);
const filesPane = usePaneWidth(`${STORAGE_PREFIX}:files-width`, 280, 'left');
const inspectorPane = usePaneWidth(`${STORAGE_PREFIX}:inspector-width`, 380, 'right');
// 閉じた欄は幅を 0 にする。境目も閉じた欄の側は出さない。
const layoutStyle = computed(() => ({
  '--files-width': showsFiles.value ? `${filesPane.width.value}px` : '0px',
  '--inspector-width': showsInspector.value ? `${inspectorPane.width.value}px` : '0px',
}));
const isResizing = computed(() => filesPane.isDragging.value || inspectorPane.isDragging.value);

const selectedEntries = computed(() =>
  selectedEntriesOf(selectedPaths.value, index.value?.definitions ?? []),
);

function toggle(path: string): void {
  selectedPaths.value = toggleSelection(selectedPaths.value, path);
}

/** 詳しい情報の欄で、同じ帳票の別の場所に描いた部品を選んだとき。 */
function selectItem(item: OverlayItem): void {
  if (selected.value !== undefined) selected.value = { ...selected.value, item };
}

function onDrop(event: DragEvent): void {
  onFilesOpened(Array.from(event.dataTransfer?.files ?? []));
}

function onFilesOpened(files: readonly File[]): void {
  if (files.length > 0) void openLocal(files);
}

async function openLocal(files: readonly File[]): Promise<void> {
  const previous = index.value;
  await openFiles(files);
  // 続けて別のファイルを開いた・読めなかったときは、索引は前のまま。前の置き場の帳票をすべて選ばないようにする。
  if (index.value === previous) return;
  selected.value = undefined;
  // ファイルを開いたときは、見つかった帳票定義をすべて並べる（ファイルを選んだ意図に合わせる）。
  selectedPaths.value = index.value?.definitions.map((entry) => entry.path) ?? [];
}
</script>

<template>
  <div
    class="app"
    :class="{
      'app--no-files': !showsFiles,
      'app--no-inspector': !showsInspector,
      'app--resizing': isResizing,
    }"
    :style="layoutStyle"
    @dragover.prevent
    @drop.prevent="onDrop"
  >
    <AppHeader
      v-model:zoom="zoom"
      v-model:options="options"
      v-model:shows-files="showsFiles"
      v-model:shows-inspector="showsInspector"
      :source="source"
      :has-server="hasServer"
      @open="onFilesOpened"
      @connect-server="connectServer"
    />
    <FileList
      v-if="index"
      class="app__files"
      :index="index"
      :selected-paths="selectedPaths"
      @toggle="toggle"
      @clear="selectedPaths = []"
    />
    <div v-else class="app__files app__hint">
      {{
        isLoading
          ? '読み込んでいます…'
          : 'JSON ファイルをここにドロップするか、上のボタンで開いてください。'
      }}
    </div>
    <PaneSplitter
      v-if="showsFiles"
      class="splitter--files"
      :pane="filesPane"
      label="帳票定義の一覧の幅"
    />
    <main class="app__cards" @click="selected = undefined">
      <p v-if="error" class="card__error">{{ error }}</p>
      <div v-if="index && selectedEntries.length === 0" class="app__hint">
        左の一覧で帳票定義にチェックを入れると、ここに並べて表示します（複数選べます）。
      </div>
      <template v-if="source && index">
        <FormCard
          v-for="entry in selectedEntries"
          :key="entry.path"
          :source="source"
          :entry="entry"
          :index="index"
          :zoom="zoom"
          :options="options"
          :revision="revision"
          :selected="selected"
          @click.stop
          @select="selected = $event"
          @close="toggle(entry.path)"
        />
      </template>
    </main>
    <PaneSplitter
      v-if="showsInspector"
      class="splitter--inspector"
      :pane="inspectorPane"
      label="部品の詳しい情報の幅"
    />
    <ComponentInspector
      class="app__inspector"
      :selected="selected"
      :part-usages="index?.partUsages"
      @select="selectItem"
    />
  </div>
</template>
